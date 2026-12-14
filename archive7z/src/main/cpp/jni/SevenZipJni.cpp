// ============================================================
// SevenZipJni.cpp - JNI bridge between Kotlin and 7-Zip 26.06
// ============================================================
//
// Single entry point used by the app:
//   SevenZipNative.nativeExtract(archive, outDir, password, listener) -> NativeResult
//
// Design notes
// - Formats: every handler compiled from Format7zF is enumerated once.
//   Only a whitelist of real archive formats is ever tried (7z, RAR4/5,
//   zip, tar, gz, ...). Disk-image / executable handlers (PE, MBR, VHD...)
//   are never used, so a random .exe is never "extracted" into sections.
// - Split archives (.7z.001 / .zip.001 / .rar.001): we concatenate the
//   numbered volumes ourselves (CVolInStream) and open the result directly.
//   This lets us report exactly which volume is missing.
// - RAR multi-volume (.part1.rar, .rar + .r00) and zip spanned (.z01):
//   handled by the handler itself through IArchiveOpenVolumeCallback.
// - Passwords: ICryptoGetTextPassword on both the open and the extract
//   callback. No password -> E_ABORT -> RC_NEED_PASSWORD so the UI can ask.
// - Path safety: every entry path is normalised; any ".." component makes
//   the entry skipped (counted in skippedUnsafe). Symlinks are never
//   created, so nothing can escape outDir.
// - Threads: 7-Zip may report progress from its own worker threads, so the
//   listener is held as a global ref and JNIEnv is attached per thread
//   (detached automatically at thread exit via a pthread key).
//
// Result codes MUST stay in sync with NativeResult.kt.

#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <cerrno>
#include <cstring>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>
#include <atomic>
#include <mutex>
#include <new>

#include "Common/Common.h"
#include "Common/MyWindows.h"
#include "Common/MyCom.h"
#include "Common/MyString.h"
#include "Windows/PropVariant.h"
#include "7zip/Archive/IArchive.h"
#include "7zip/IPassword.h"
#include "7zVersion.h"

// Exported by upstream ArchiveExports.cpp / DllExports2.cpp (same .so).
STDAPI CreateObject(const GUID *clsid, const GUID *iid, void **outObject);
STDAPI GetNumberOfFormats(UINT32 *numFormats);
STDAPI GetHandlerProperty2(UInt32 formatIndex, PROPID propID, PROPVARIANT *value);

#define LOG_TAG "archive7z"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

enum : int {
  RC_OK = 0,
  RC_NEED_PASSWORD = 1,
  RC_WRONG_PASSWORD = 2,
  RC_MISSING_VOLUME = 3,
  RC_NOT_ARCHIVE = 4,
  RC_CORRUPT = 5,
  RC_UNSUPPORTED_METHOD = 6,
  RC_CANCELLED = 7,
  RC_IO_ERROR = 8,
  RC_DISK_FULL = 9,
  RC_OPEN_FAILED = 10,
  RC_OUT_OF_MEMORY = 11,
  RC_INTERNAL = 99
};

const HRESULT kHrFail = (HRESULT)0x80004005L;
const HRESULT kHrInvalidArg = (HRESULT)0x80070057L;
const HRESULT kHrOutOfMemory = (HRESULT)0x8007000EL;
const UInt64 kReportStep = (UInt64)1 << 20;  // report progress every 1 MB

namespace NOp = NArchive::NExtract::NOperationResult;

// ---------------------------------------------------------------- JNIEnv
JavaVM *gVm = nullptr;
pthread_key_t gEnvKey;

void detachThread(void *) { if (gVm) gVm->DetachCurrentThread(); }

JNIEnv *currentEnv() {
  if (!gVm) return nullptr;
  JNIEnv *env = nullptr;
  const jint r = gVm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
  if (r == JNI_OK) return env;
  if (r == JNI_EDETACHED && gVm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
    pthread_setspecific(gEnvKey, env);
    return env;
  }
  return nullptr;
}

// ---------------------------------------------------------------- text
void appendUtf8(std::string &o, uint32_t c) {
  if (c > 0x10FFFF || (c >= 0xD800 && c <= 0xDFFF)) c = 0xFFFD;
  if (c < 0x80) { o += (char)c; }
  else if (c < 0x800) { o += (char)(0xC0 | (c >> 6)); o += (char)(0x80 | (c & 0x3F)); }
  else if (c < 0x10000) {
    o += (char)(0xE0 | (c >> 12)); o += (char)(0x80 | ((c >> 6) & 0x3F)); o += (char)(0x80 | (c & 0x3F));
  } else {
    o += (char)(0xF0 | (c >> 18)); o += (char)(0x80 | ((c >> 12) & 0x3F));
    o += (char)(0x80 | ((c >> 6) & 0x3F)); o += (char)(0x80 | (c & 0x3F));
  }
}

std::vector<uint32_t> decodeUtf8(const std::string &s) {
  std::vector<uint32_t> out;
  size_t i = 0;
  const size_t n = s.size();
  while (i < n) {
    const unsigned char b = (unsigned char)s[i++];
    uint32_t c; int extra;
    if (b < 0x80) { c = b; extra = 0; }
    else if ((b & 0xE0) == 0xC0) { c = b & 0x1F; extra = 1; }
    else if ((b & 0xF0) == 0xE0) { c = b & 0x0F; extra = 2; }
    else if ((b & 0xF8) == 0xF0) { c = b & 0x07; extra = 3; }
    else { out.push_back(0xFFFD); continue; }
    for (int k = 0; k < extra; k++) {
      if (i >= n || ((unsigned char)s[i] & 0xC0) != 0x80) { c = 0xFFFD; break; }
      c = (c << 6) | ((unsigned char)s[i++] & 0x3F);
    }
    out.push_back(c > 0x10FFFF ? 0xFFFD : c);
  }
  return out;
}

// Java UTF-16 -> code points (unpaired surrogates become U+FFFD).
std::vector<uint32_t> javaCodePoints(JNIEnv *env, jstring s) {
  std::vector<uint32_t> cps;
  if (!s) return cps;
  const jsize n = env->GetStringLength(s);
  const jchar *p = env->GetStringChars(s, nullptr);
  if (!p) return cps;
  for (jsize i = 0; i < n; i++) {
    uint32_t c = p[i];
    if (c >= 0xD800 && c <= 0xDBFF && i + 1 < n && p[i + 1] >= 0xDC00 && p[i + 1] <= 0xDFFF) {
      c = 0x10000 + ((c - 0xD800) << 10) + (uint32_t)(p[i + 1] - 0xDC00);
      i++;
    } else if (c >= 0xD800 && c <= 0xDFFF) {
      c = 0xFFFD;
    }
    cps.push_back(c);
  }
  env->ReleaseStringChars(s, p);
  return cps;
}

std::string javaToUtf8(JNIEnv *env, jstring s) {
  std::string o;
  for (uint32_t c : javaCodePoints(env, s)) appendUtf8(o, c);
  return o;
}

UString javaToUString(JNIEnv *env, jstring s) {
  UString u;
  for (uint32_t c : javaCodePoints(env, s)) u += (wchar_t)c;
  return u;
}

UString utf8ToUString(const std::string &s) {
  UString u;
  for (uint32_t c : decodeUtf8(s)) u += (wchar_t)c;
  return u;
}

std::string wideToUtf8(const wchar_t *w) {
  std::string o;
  if (!w) return o;
  for (; *w; w++) appendUtf8(o, (uint32_t)*w);
  return o;
}

jstring toJString(JNIEnv *env, const std::string &s) {
  std::vector<jchar> u;
  u.reserve(s.size());
  for (uint32_t c : decodeUtf8(s)) {
    if (c >= 0x10000) {
      c -= 0x10000;
      u.push_back((jchar)(0xD800 + (c >> 10)));
      u.push_back((jchar)(0xDC00 + (c & 0x3FF)));
    } else {
      u.push_back((jchar)c);
    }
  }
  return env->NewString(u.data(), (jsize)u.size());
}

std::string lowerAscii(std::string s) {
  for (char &c : s) if (c >= 'A' && c <= 'Z') c = (char)(c - 'A' + 'a');
  return s;
}

std::string errText(int e) { return std::string(strerror(e)); }

// Normalises an in-archive path into a safe relative UTF-8 path.
// Returns false if the path tries to climb out ("..").
bool sanitizeRelPath(const UString &p, std::string &out) {
  out.clear();
  std::string comp;
  auto flush = [&]() -> bool {
    if (comp.empty() || comp == ".") { comp.clear(); return true; }
    if (comp == "..") return false;
    if (comp.size() > 255) {  // ext4/f2fs/FUSE name limit, cut on a UTF-8 boundary
      size_t cut = 255;
      while (cut > 0 && ((unsigned char)comp[cut] & 0xC0) == 0x80) cut--;
      comp.resize(cut);
    }
    if (!out.empty()) out += '/';
    out += comp;
    comp.clear();
    return true;
  };
  static const char kBad[] = ":*?\"<>|";
  for (unsigned i = 0; i < p.Len(); i++) {
    uint32_t c = (uint32_t)p[i];
    if (c == '/' || c == '\\') { if (!flush()) return false; continue; }
    if (c < 0x20 || (c < 0x80 && strchr(kBad, (int)c) != nullptr)) c = '_';
    appendUtf8(comp, c);
  }
  return flush();
}

// ---------------------------------------------------------------- files
int openRead(const std::string &p) {
  int fd;
  do { fd = ::open(p.c_str(), O_RDONLY | O_CLOEXEC); } while (fd < 0 && errno == EINTR);
  return fd;
}

bool isDir(const std::string &p) {
  struct stat st;
  return ::stat(p.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

// mkdir -p. Returns 0 or an errno value.
int mkdirs(const std::string &path) {
  if (path.empty()) return EINVAL;
  if (isDir(path)) return 0;
  size_t pos = 0;
  while (true) {
    pos = path.find('/', pos + 1);
    const std::string sub = path.substr(0, pos);
    if (!sub.empty() && !isDir(sub)) {
      if (::mkdir(sub.c_str(), 0777) != 0 && errno != EEXIST) return errno;
      if (!isDir(sub)) return ENOTDIR;
    }
    if (pos == std::string::npos) break;
  }
  return 0;
}

// Read-only stream over one file or several numbered volumes back to back.
Z7_CLASS_IMP_COM_1(CVolInStream, IInStream)
  Z7_IFACE_COM7_IMP(ISequentialInStream)
public:
  std::vector<int> fds;
  std::vector<UInt64> starts;
  UInt64 total = 0;
  UInt64 pos = 0;
  ~CVolInStream() { for (int fd : fds) ::close(fd); }
  // Takes ownership of fd.
  bool add(int fd) {
    struct stat st;
    if (fstat(fd, &st) != 0) { ::close(fd); return false; }
    starts.push_back(total);
    fds.push_back(fd);
    total += (UInt64)st.st_size;
    return true;
  }
};

Z7_COM7F_IMF(CVolInStream::Read(void *data, UInt32 size, UInt32 *processedSize))
{
  if (processedSize) *processedSize = 0;
  if (size == 0 || pos >= total || fds.empty()) return S_OK;
  size_t vi = 0;
  while (vi + 1 < starts.size() && starts[vi + 1] <= pos) vi++;
  const UInt64 volEnd = (vi + 1 < starts.size()) ? starts[vi + 1] : total;
  const UInt64 avail = volEnd - pos;
  if (size > avail) size = (UInt32)avail;
  ssize_t r;
  do { r = ::pread(fds[vi], data, size, (off_t)(pos - starts[vi])); } while (r < 0 && errno == EINTR);
  if (r < 0) return kHrFail;
  pos += (UInt64)r;
  if (processedSize) *processedSize = (UInt32)r;
  return S_OK;
}

Z7_COM7F_IMF(CVolInStream::Seek(Int64 offset, UInt32 seekOrigin, UInt64 *newPosition))
{
  Int64 base;
  switch (seekOrigin) {
    case 0: base = 0; break;
    case 1: base = (Int64)pos; break;
    case 2: base = (Int64)total; break;
    default: return kHrInvalidArg;
  }
  const Int64 np = base + offset;
  if (np < 0) return kHrInvalidArg;
  pos = (UInt64)np;
  if (newPosition) *newPosition = pos;
  return S_OK;
}

Z7_CLASS_IMP_COM_1(COutFd, ISequentialOutStream)
public:
  int fd = -1;
  int err = 0;
  ~COutFd() { finish(); }
  bool open(const std::string &p) {
    do { fd = ::open(p.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644); } while (fd < 0 && errno == EINTR);
    if (fd < 0) { err = errno; return false; }
    return true;
  }
  // Closes the file; returns the first error seen (0 = ok).
  int finish() {
    if (fd >= 0) {
      const int r = ::close(fd);
      fd = -1;
      if (r != 0 && err == 0) err = errno;
    }
    return err;
  }
};

Z7_COM7F_IMF(COutFd::Write(const void *data, UInt32 size, UInt32 *processedSize))
{
  if (processedSize) *processedSize = 0;
  if (fd < 0) return kHrFail;
  const char *p = static_cast<const char *>(data);
  UInt32 left = size;
  while (left > 0) {
    const ssize_t w = ::write(fd, p, left);
    if (w < 0) {
      if (errno == EINTR) continue;
      err = errno;
      return kHrFail;
    }
    p += w;
    left -= (UInt32)w;
    if (processedSize) *processedSize += (UInt32)w;
  }
  return S_OK;
}

// ---------------------------------------------------------------- listener
struct Bridge {
  JNIEnv *ownerEnv;
  jobject listener = nullptr;
  jmethodID mStart = nullptr;
  jmethodID mProgress = nullptr;
  std::atomic<bool> cancelled{false};
  std::atomic<UInt64> lastReported{0};
  std::atomic<UInt64> total{0};
  UInt32 count = 0;
  std::mutex mu;

  Bridge(JNIEnv *env, jobject l) : ownerEnv(env) {
    if (!l) return;
    listener = env->NewGlobalRef(l);
    jclass c = env->GetObjectClass(l);
    mStart = env->GetMethodID(c, "onStart", "(JI)V");
    mProgress = env->GetMethodID(c, "onProgress", "(JJ)Z");
    env->DeleteLocalRef(c);
    if (env->ExceptionCheck()) { env->ExceptionClear(); mStart = nullptr; mProgress = nullptr; }
  }
  ~Bridge() { if (listener) ownerEnv->DeleteGlobalRef(listener); }

  // A throwing listener is treated as "cancel" - never leave it pending.
  bool javaFailed(JNIEnv *env) {
    if (!env->ExceptionCheck()) return false;
    env->ExceptionClear();
    cancelled = true;
    return true;
  }

  void start(UInt64 t) {
    total = t;
    if (!listener || !mStart) return;
    std::lock_guard<std::mutex> g(mu);
    JNIEnv *env = currentEnv();
    if (!env) return;
    env->CallVoidMethod(listener, mStart, (jlong)t, (jint)count);
    javaFailed(env);
  }

  // Returns false when the user cancelled.
  bool progress(UInt64 done) {
    if (cancelled) return false;
    if (!listener || !mProgress) return true;
    const UInt64 last = lastReported.load();
    if (done >= last && done - last < kReportStep && done != total.load()) return true;
    std::lock_guard<std::mutex> g(mu);
    lastReported = done;
    JNIEnv *env = currentEnv();
    if (!env) return true;
    const jboolean keep = env->CallBooleanMethod(listener, mProgress, (jlong)done, (jlong)total.load());
    if (javaFailed(env)) return false;
    if (!keep) cancelled = true;
    return !cancelled;
  }
};

// ---------------------------------------------------------------- formats
struct FormatInfo {
  std::string name;
  std::string lname;
  GUID clsid;
  std::vector<std::string> exts;
};

std::vector<FormatInfo> gFormats;
std::once_flag gFormatsOnce;

// Real archive formats only, in probe order.
const char *const kWhitelist[] = {
  "7z", "rar5", "rar", "zip", "tar", "gzip", "bzip2", "xz", "zstd",
  "cab", "iso", "udf", "lzh", "arj", "wim"
};

void loadFormats() {
  UINT32 n = 0;
  if (GetNumberOfFormats(&n) != S_OK) return;
  for (UInt32 i = 0; i < n; i++) {
    FormatInfo f;
    {
      NWindows::NCOM::CPropVariant p;
      if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kName, &p) != S_OK || p.vt != VT_BSTR) continue;
      f.name = wideToUtf8(p.bstrVal);
    }
    {
      NWindows::NCOM::CPropVariant p;
      if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kClassID, &p) != S_OK || p.vt != VT_BSTR
          || SysStringByteLen(p.bstrVal) != sizeof(GUID)) continue;
      memcpy(&f.clsid, p.bstrVal, sizeof(GUID));
    }
    {
      NWindows::NCOM::CPropVariant p;
      if (GetHandlerProperty2(i, NArchive::NHandlerPropID::kExtension, &p) == S_OK && p.vt == VT_BSTR) {
        const std::string all = lowerAscii(wideToUtf8(p.bstrVal));
        size_t s = 0;
        while (s < all.size()) {
          size_t e = all.find(' ', s);
          if (e == std::string::npos) e = all.size();
          if (e > s) f.exts.push_back(all.substr(s, e - s));
          s = e + 1;
        }
      }
    }
    f.lname = lowerAscii(f.name);
    gFormats.push_back(f);
  }
}

const FormatInfo *findFormat(const char *lname) {
  for (const FormatInfo &f : gFormats) if (f.lname == lname) return &f;
  return nullptr;
}

// Formats whose extension list contains ext come first, then the rest.
std::vector<const FormatInfo *> candidates(const std::string &ext) {
  std::vector<const FormatInfo *> first, rest;
  for (const char *w : kWhitelist) {
    const FormatInfo *f = findFormat(w);
    if (!f) continue;
    bool match = false;
    for (const std::string &e : f->exts) if (e == ext) { match = true; break; }
    (match ? first : rest).push_back(f);
  }
  first.insert(first.end(), rest.begin(), rest.end());
  return first;
}

// ---------------------------------------------------------------- run state
// Everything one nativeExtract call needs. Callbacks only touch this.
struct Run {
  Bridge *bridge = nullptr;
  std::string archivePath;   // full path of the (first) archive file
  std::string dir;           // its folder, no trailing slash
  std::string fileName;      // its file name
  std::string baseName;      // name used for nameless items (.gz / .xz)
  std::string outDir;        // destination folder, no trailing slash
  bool hasPassword = false;
  UString password;
  bool passwordAsked = false;
  int code = RC_OK;          // first failure wins
  std::string message;
  std::string missingVolume;
  UInt32 fileCount = 0;
  UInt32 skippedUnsafe = 0;

  void fail(int c, const std::string &m) {
    if (code != RC_OK) return;
    code = c;
    message = m;
  }
  bool cancelled() const { return bridge != nullptr && bridge->cancelled.load(); }
};

int ioCode(int e) { return (e == ENOSPC || e == EDQUOT) ? RC_DISK_FULL : RC_IO_ERROR; }

std::string hrText(HRESULT hr) {
  char b[16];
  snprintf(b, sizeof(b), "0x%08X", (unsigned)hr);
  return std::string(b);
}

bool boolProp(IInArchive *a, UInt32 i, PROPID id) {
  NWindows::NCOM::CPropVariant p;
  if (a->GetProperty(i, id, &p) != S_OK) return false;
  return p.vt == VT_BOOL && p.boolVal != VARIANT_FALSE;
}

UInt64 u64Prop(IInArchive *a, UInt32 i, PROPID id) {
  NWindows::NCOM::CPropVariant p;
  if (a->GetProperty(i, id, &p) != S_OK) return 0;
  switch (p.vt) {
    case VT_UI8: return p.uhVal.QuadPart;
    case VT_UI4: return p.ulVal;
    case VT_UI2: return p.uiVal;
    case VT_UI1: return p.bVal;
    default: return 0;
  }
}

HRESULT givePassword(Run *run, BSTR *password) {
  run->passwordAsked = true;
  if (!run->hasPassword) {
    run->fail(RC_NEED_PASSWORD, "archive is encrypted");
    return E_ABORT;
  }
  return StringToBstr(run->password, password);
}

// ---------------------------------------------------------------- names
std::string volumeName(const std::string &prefix, unsigned i) {
  char b[16];
  snprintf(b, sizeof(b), "%03u", i);
  return prefix + b;
}

// "Game.7z.001" -> prefix "Game.7z.", inner "7z". False if not a .001 file.
bool splitFirst(const std::string &name, std::string &prefix, std::string &inner) {
  const std::string l = lowerAscii(name);
  if (l.size() < 5 || l.compare(l.size() - 4, 4, ".001") != 0) return false;
  prefix = name.substr(0, name.size() - 3);
  const std::string stem = l.substr(0, l.size() - 4);
  const size_t dot = stem.rfind('.');
  inner = (dot == std::string::npos) ? std::string() : stem.substr(dot + 1);
  return true;
}

std::string lastExt(const std::string &lname) {
  const size_t dot = lname.rfind('.');
  if (dot == std::string::npos || dot == 0) return std::string();
  return lname.substr(dot + 1);
}

// "Game.part1.rar" / "Game.7z.001" / "Game.zip" -> "Game"
std::string baseNameOf(const std::string &fileName, bool split) {
  std::string b = fileName;
  if (split) b.resize(b.size() - 4);
  size_t dot = b.rfind('.');
  if (dot != std::string::npos && dot > 0) b.resize(dot);
  const std::string l = lowerAscii(b);
  dot = l.rfind('.');
  if (dot != std::string::npos && dot > 0 && l.size() > dot + 5 && l.compare(dot, 5, ".part") == 0) {
    bool digits = true;
    for (size_t i = dot + 5; i < l.size(); i++) if (l[i] < '0' || l[i] > '9') { digits = false; break; }
    if (digits) b.resize(dot);
  }
  if (b.empty()) b = "file";
  return b;
}

bool hasExt(const FormatInfo *f, const std::string &ext) {
  if (ext.empty()) return false;
  for (const std::string &e : f->exts) if (e == ext) return true;
  return false;
}

// ---------------------------------------------------------------- open callback
class COpenCallback Z7_final:
  public IArchiveOpenCallback,
  public IArchiveOpenVolumeCallback,
  public ICryptoGetTextPassword,
  public CMyUnknownImp
{
  Z7_IFACES_IMP_UNK_3(IArchiveOpenCallback, IArchiveOpenVolumeCallback, ICryptoGetTextPassword)
public:
  Run *run;
  bool splitMode = false;   // volumes already joined by us -> never open more
  UString name;             // file name reported as kpidName
  UInt64 size = 0;
  explicit COpenCallback(Run *r) : run(r) {}
};

Z7_COM7F_IMF(COpenCallback::SetTotal(const UInt64 * /* files */, const UInt64 * /* bytes */))
{
  return S_OK;
}

Z7_COM7F_IMF(COpenCallback::SetCompleted(const UInt64 * /* files */, const UInt64 * /* bytes */))
{
  return run->cancelled() ? E_ABORT : S_OK;
}

Z7_COM7F_IMF(COpenCallback::GetProperty(PROPID propID, PROPVARIANT *value))
{
  NWindows::NCOM::CPropVariant prop;
  if (propID == kpidName) prop = name;
  else if (propID == kpidSize) prop = size;
  return prop.Detach(value);
}

// RAR / zip handlers ask for sibling volumes by plain file name.
Z7_COM7F_IMF(COpenCallback::GetStream(const wchar_t *volName, IInStream **inStream))
{
  *inStream = nullptr;
  if (splitMode || !volName) return S_FALSE;
  const std::string n = wideToUtf8(volName);
  if (n.empty() || n == "." || n == ".." || n.find('/') != std::string::npos) return S_FALSE;
  const int fd = openRead(run->dir + "/" + n);
  if (fd < 0) {
    // The handler also probes one past the last volume; that is normal.
    // We only report it if extraction later runs out of data.
    if (run->missingVolume.empty()) run->missingVolume = n;
    return S_FALSE;
  }
  CVolInStream *spec = new CVolInStream;
  CMyComPtr<IInStream> s(spec);
  if (!spec->add(fd)) return S_FALSE;
  *inStream = s.Detach();
  return S_OK;
}

Z7_COM7F_IMF(COpenCallback::CryptoGetTextPassword(BSTR *password))
{
  return givePassword(run, password);
}

// ---------------------------------------------------------------- extract callback
class CExtractCallback Z7_final:
  public IArchiveExtractCallback,
  public ICryptoGetTextPassword,
  public CMyUnknownImp
{
  Z7_IFACES_IMP_UNK_2(IArchiveExtractCallback, ICryptoGetTextPassword)
  Z7_IFACE_COM7_IMP(IProgress)
public:
  Run *run;
  IInArchive *arc;
  COutFd *outSpec = nullptr;
  CMyComPtr<ISequentialOutStream> out;
  std::string curPath;   // full path of the file being written
  std::string curRel;    // same, relative to outDir (for messages)
  bool curEncrypted = false;
  CExtractCallback(Run *r, IInArchive *a) : run(r), arc(a) {}

  // Drops an unfinished file. Returns its write error (0 = none).
  int abandon() {
    if (!outSpec) return 0;
    const int e = outSpec->finish();
    outSpec = nullptr;
    out.Release();
    ::unlink(curPath.c_str());
    return e;
  }
};

Z7_COM7F_IMF(CExtractCallback::SetTotal(UInt64 size))
{
  run->bridge->total = size;
  return S_OK;
}

Z7_COM7F_IMF(CExtractCallback::SetCompleted(const UInt64 *completeValue))
{
  if ((completeValue && !run->bridge->progress(*completeValue)) || run->cancelled()) {
    run->fail(RC_CANCELLED, "cancelled by user");
    return E_ABORT;
  }
  return S_OK;
}

Z7_COM7F_IMF(CExtractCallback::GetStream(UInt32 index, ISequentialOutStream **outStream, Int32 askExtractMode))
{
  *outStream = nullptr;
  abandon();
  curEncrypted = false;
  curRel.clear();
  if (run->cancelled()) {
    run->fail(RC_CANCELLED, "cancelled by user");
    return E_ABORT;
  }
  if (askExtractMode != NArchive::NExtract::NAskMode::kExtract) return S_OK;
  if (boolProp(arc, index, kpidIsAltStream)) return S_OK;
  curEncrypted = boolProp(arc, index, kpidEncrypted);
  const bool dir = boolProp(arc, index, kpidIsDir);
  UString path;
  {
    NWindows::NCOM::CPropVariant p;
    const HRESULT hr = arc->GetProperty(index, kpidPath, &p);
    if (hr != S_OK) return hr;
    if (p.vt == VT_BSTR) path = p.bstrVal;
  }
  if (path.IsEmpty() && !dir) path = utf8ToUString(run->baseName);
  std::string rel;
  if (!sanitizeRelPath(path, rel)) {
    run->skippedUnsafe++;
    return S_OK;
  }
  if (rel.empty()) return S_OK;
  const std::string full = run->outDir + "/" + rel;
  if (dir) {
    const int e = mkdirs(full);
    if (e) {
      run->fail(ioCode(e), "cannot create folder " + rel + ": " + errText(e));
      return E_ABORT;
    }
    return S_OK;
  }
  const int e = mkdirs(full.substr(0, full.rfind('/')));
  if (e) {
    run->fail(ioCode(e), "cannot create folder for " + rel + ": " + errText(e));
    return E_ABORT;
  }
  COutFd *spec = new COutFd;
  CMyComPtr<ISequentialOutStream> loc(spec);
  if (!spec->open(full)) {
    const int oe = spec->err;
    run->fail(ioCode(oe), "cannot create file " + rel + ": " + errText(oe));
    return E_ABORT;
  }
  outSpec = spec;
  out = loc;
  curPath = full;
  curRel = rel;
  *outStream = loc.Detach();
  return S_OK;
}

Z7_COM7F_IMF(CExtractCallback::PrepareOperation(Int32 /* askExtractMode */))
{
  return S_OK;
}

Z7_COM7F_IMF(CExtractCallback::SetOperationResult(Int32 opRes))
{
  const bool wrote = outSpec != nullptr;
  int ioErr = 0;
  if (wrote) {
    ioErr = outSpec->finish();
    outSpec = nullptr;
    out.Release();
  }
  // kDataAfterEnd: the item itself is complete, only junk follows it.
  if (opRes == NOp::kOK || opRes == NOp::kDataAfterEnd) {
    if (ioErr) {
      ::unlink(curPath.c_str());
      run->fail(ioCode(ioErr), "cannot write " + curRel + ": " + errText(ioErr));
      return E_ABORT;
    }
    if (wrote) run->fileCount++;
    return S_OK;
  }
  if (wrote) ::unlink(curPath.c_str());
  const std::string at = curRel.empty() ? std::string() : (" (" + curRel + ")");
  switch (opRes) {
    case NOp::kWrongPassword:
      run->fail(RC_WRONG_PASSWORD, "wrong password" + at);
      break;
    case NOp::kDataError:
    case NOp::kCRCError:
      if (curEncrypted || run->passwordAsked)
        run->fail(run->hasPassword ? RC_WRONG_PASSWORD : RC_NEED_PASSWORD, "wrong password or damaged data" + at);
      else
        run->fail(RC_CORRUPT, "damaged data" + at);
      break;
    case NOp::kUnsupportedMethod:
      run->fail(RC_UNSUPPORTED_METHOD, "unsupported compression method" + at);
      break;
    case NOp::kUnavailable:
    case NOp::kUnexpectedEnd:
      if (!run->missingVolume.empty())
        run->fail(RC_MISSING_VOLUME, "missing volume " + run->missingVolume);
      else
        run->fail(RC_CORRUPT, "archive ends unexpectedly" + at);
      break;
    case NOp::kIsNotArc:
      run->fail(RC_NOT_ARCHIVE, "not an archive");
      break;
    default:
      run->fail(RC_CORRUPT, "archive headers are damaged" + at);
      break;
  }
  return E_ABORT;
}

Z7_COM7F_IMF(CExtractCallback::CryptoGetTextPassword(BSTR *password))
{
  return givePassword(run, password);
}

// ---------------------------------------------------------------- main flow
void doExtract(JNIEnv *env, jstring jArchive, jstring jOutDir, jstring jPassword, Run &run) {
  std::call_once(gFormatsOnce, loadFormats);
  if (gFormats.empty()) { run.fail(RC_INTERNAL, "no archive formats available"); return; }
  if (!jArchive || !jOutDir) { run.fail(RC_INTERNAL, "archive or output path is null"); return; }
  run.archivePath = javaToUtf8(env, jArchive);
  run.outDir = javaToUtf8(env, jOutDir);
  while (run.outDir.size() > 1 && run.outDir.back() == '/') run.outDir.pop_back();
  if (jPassword) { run.hasPassword = true; run.password = javaToUString(env, jPassword); }
  if (run.archivePath.empty() || run.outDir.empty()) { run.fail(RC_INTERNAL, "empty path"); return; }

  const size_t slash = run.archivePath.rfind('/');
  if (slash == std::string::npos) { run.dir = "."; run.fileName = run.archivePath; }
  else { run.dir = run.archivePath.substr(0, slash); run.fileName = run.archivePath.substr(slash + 1); }
  if (run.fileName.empty() || isDir(run.archivePath)) { run.fail(RC_OPEN_FAILED, "not a file"); return; }

  std::string prefix, inner;
  const bool split = splitFirst(run.fileName, prefix, inner);
  run.baseName = baseNameOf(run.fileName, split);
  const std::string ext = split ? inner : lastExt(lowerAscii(run.fileName));

  CVolInStream *inSpec = new CVolInStream;
  CMyComPtr<IInStream> inStream(inSpec);
  {
    const int fd = openRead(run.archivePath);
    if (fd < 0) { const int e = errno; run.fail(RC_OPEN_FAILED, "cannot open archive: " + errText(e)); return; }
    if (!inSpec->add(fd)) { run.fail(RC_OPEN_FAILED, "cannot read archive"); return; }
  }
  if (split) {
    unsigned i = 2;
    for (; i < 100000; i++) {
      const std::string vn = volumeName(prefix, i);
      const int fd = openRead(run.dir + "/" + vn);
      if (fd < 0) { run.missingVolume = vn; break; }  // next expected volume
      if (!inSpec->add(fd)) { run.fail(RC_OPEN_FAILED, "cannot read volume " + vn); return; }
    }
    // A hole in the numbering (002 missing but 003 present) is certain.
    if (::access((run.dir + "/" + volumeName(prefix, i + 1)).c_str(), F_OK) == 0) {
      run.fail(RC_MISSING_VOLUME, "missing volume " + run.missingVolume);
      return;
    }
  }

  COpenCallback *ocSpec = new COpenCallback(&run);
  CMyComPtr<IArchiveOpenCallback> openCb(ocSpec);
  ocSpec->splitMode = split;
  ocSpec->name = utf8ToUString(run.fileName);
  ocSpec->size = inSpec->total;

  const UInt64 scan = (UInt64)1 << 23;
  CMyComPtr<IInArchive> arc;
  for (const FormatInfo *f : candidates(ext)) {
    if (run.cancelled()) { run.fail(RC_CANCELLED, "cancelled by user"); return; }
    CMyComPtr<IInArchive> a;
    if (CreateObject(&f->clsid, &IID_IInArchive, (void **)&a) != S_OK || !a) continue;
    inStream->Seek(0, 0, nullptr);
    if (!split) run.missingVolume.clear();
    run.passwordAsked = false;
    // Matching extension: allow a signature search (SFX stubs etc.).
    // Other formats: only accept a signature at offset 0.
    const HRESULT hr = a->Open(inStream, hasExt(f, ext) ? &scan : nullptr, openCb);
    if (hr == S_OK) { arc = a; break; }
    a->Close();
    if (run.code != RC_OK) return;  // need password / cancelled
    if (hr == kHrOutOfMemory) { run.fail(RC_OUT_OF_MEMORY, "out of memory while opening"); return; }
    if (run.passwordAsked) {
      run.fail(run.hasPassword ? RC_WRONG_PASSWORD : RC_NEED_PASSWORD, "wrong password");
      return;
    }
  }
  if (!arc) {
    if (split) run.fail(RC_MISSING_VOLUME, "split archive cannot be opened, maybe missing " + run.missingVolume);
    else run.fail(RC_NOT_ARCHIVE, "not a supported archive or the archive is damaged");
    return;
  }

  UInt32 n = 0;
  if (arc->GetNumberOfItems(&n) != S_OK) n = 0;
  UInt32 files = 0;
  UInt64 total = 0;
  for (UInt32 k = 0; k < n; k++) {
    if (boolProp(arc, k, kpidIsDir) || boolProp(arc, k, kpidIsAltStream)) continue;
    files++;
    total += u64Prop(arc, k, kpidSize);
  }
  const int de = mkdirs(run.outDir);
  if (de) {
    run.fail(ioCode(de), "cannot create output folder: " + errText(de));
    arc->Close();
    return;
  }
  run.bridge->count = files;
  run.bridge->start(total);

  CExtractCallback *ecSpec = new CExtractCallback(&run, arc);
  CMyComPtr<IArchiveExtractCallback> ecb(ecSpec);
  const HRESULT hr = arc->Extract(nullptr, (UInt32)(Int32)-1, 0, ecb);
  const int le = ecSpec->abandon();
  arc->Close();
  if (run.code != RC_OK) return;
  if (run.cancelled()) { run.fail(RC_CANCELLED, "cancelled by user"); return; }
  if (le) { run.fail(ioCode(le), "write failed: " + errText(le)); return; }
  if (hr == kHrOutOfMemory) { run.fail(RC_OUT_OF_MEMORY, "out of memory while extracting"); return; }
  if (hr != S_OK) { run.fail(RC_CORRUPT, "extraction failed (" + hrText(hr) + ")"); return; }
}

// NativeResult(code: Int, message: String?, missingVolume: String?, fileCount: Int, skippedUnsafe: Int)
jobject makeResult(JNIEnv *env, const Run &r) {
  if (env->ExceptionCheck()) env->ExceptionClear();
  jclass c = env->FindClass("com/galstruo/archive7z/NativeResult");
  if (!c) { env->ExceptionClear(); return nullptr; }
  jmethodID ctor = env->GetMethodID(c, "<init>", "(ILjava/lang/String;Ljava/lang/String;II)V");
  if (!ctor) { env->ExceptionClear(); env->DeleteLocalRef(c); return nullptr; }
  jstring msg = toJString(env, r.message);
  jstring miss = (r.code == RC_MISSING_VOLUME && !r.missingVolume.empty()) ? toJString(env, r.missingVolume) : nullptr;
  jobject o = env->NewObject(c, ctor, (jint)r.code, msg, miss, (jint)r.fileCount, (jint)r.skippedUnsafe);
  if (env->ExceptionCheck()) { env->ExceptionClear(); o = nullptr; }
  if (msg) env->DeleteLocalRef(msg);
  if (miss) env->DeleteLocalRef(miss);
  env->DeleteLocalRef(c);
  return o;
}

}  // namespace

// ---------------------------------------------------------------- JNI exports
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void * /* reserved */) {
  gVm = vm;
  if (pthread_key_create(&gEnvKey, detachThread) != 0) return JNI_ERR;
  return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_galstruo_archive7z_SevenZipNative_nativeExtract(
    JNIEnv *env, jobject /* thiz */, jstring jArchive, jstring jOutDir, jstring jPassword, jobject jListener) {
  Run run;
  try {
    Bridge bridge(env, jListener);
    run.bridge = &bridge;
    try {
      doExtract(env, jArchive, jOutDir, jPassword, run);
    } catch (const std::bad_alloc &) {
      run.fail(RC_OUT_OF_MEMORY, "out of memory");
    } catch (...) {
      run.fail(RC_INTERNAL, "unexpected native error");
    }
    if (run.code == RC_OK && bridge.cancelled.load()) run.fail(RC_CANCELLED, "cancelled by user");
    run.bridge = nullptr;
  } catch (...) {
    run.bridge = nullptr;
    run.fail(RC_INTERNAL, "unexpected native error");
  }
  if (run.code != RC_OK) LOGW("extract failed: code=%d %s", run.code, run.message.c_str());
  return makeResult(env, run);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_galstruo_archive7z_SevenZipNative_nativeVersion(JNIEnv *env, jobject /* thiz */) {
  return toJString(env, std::string(MY_VERSION));
}
