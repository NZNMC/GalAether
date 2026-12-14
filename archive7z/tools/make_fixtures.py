#!/usr/bin/env python3
# -*- coding: utf-8 -*-
'''
GalAether / archive7z 测试压缩包生成器

作用：在开发机（Windows，已装 7-Zip 和 WinRAR）上生成一整套内容固定的测试压缩包，
输出到 archive7z/src/androidTest/assets/fixtures/，给真机或模拟器上的解压测试用。

每次运行都会清空并重建输出目录。工作目录 .cache/fixtures-work 成功后删除，失败时保留方便排查。
结束前会检查：
  1. 「应该能解压」的包：7z t 通过，并且 7z x 解出来逐文件 sha256 与原始内容一致；
  2. 「应该失败」的包：7z 也确实失败；带密码的包用错误密码必须失败；
  3. 写出纯 ASCII 的 manifest.json（密码、目录树、每个包的预期结果、被跳过的包）；
  4. 总大小不超过 8 MB。

运行：python archive7z/tools/make_fixtures.py
'''

import hashlib
import json
import os
import random
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'archive7z' / 'src' / 'androidTest' / 'assets' / 'fixtures'
WORK = ROOT / '.cache' / 'fixtures-work'
SEVEN_ZIP = Path('C:/Program Files/7-Zip/7z.exe')
RAR = Path('C:/Program Files/WinRAR/Rar.exe')

SEED = 20261212
FIXED_MTIME = 1797033600  # 2026-12-12 00:00:00 UTC，让包里的时间戳固定
SPLIT = '-v100k'          # 分卷大小，约 3 卷一套
PWD = 'galaether123'
PWD_CJK = 'galaether-测试'
PWD_WRONG = 'wrong-password'
MAX_TOTAL = 8 * 1024 * 1024

RAR4_SIG = b'Rar!' + bytes([0x1A, 0x07, 0x00])
RAR5_SIG = b'Rar!' + bytes([0x1A, 0x07, 0x01, 0x00])

FIXTURES = []
SKIPPED = []


# ---------- 通用小工具 ----------

def run(cmd, cwd):
    proc = subprocess.run([str(c) for c in cmd], cwd=str(cwd), capture_output=True,
                          stdin=subprocess.DEVNULL)
    out = proc.stdout.decode('utf-8', 'replace') + proc.stderr.decode('utf-8', 'replace')
    return proc.returncode, out


def must(cmd, cwd):
    code, out = run(cmd, cwd)
    if code != 0:
        shown = ' '.join(str(c) for c in cmd)
        raise RuntimeError('命令失败（返回 %d）：%s\n%s' % (code, shown, out.strip()[-2000:]))
    return out


def first_line(exe):
    code, out = run([exe], WORK)
    for line in out.splitlines():
        if line.strip():
            return line.strip()
    return ''


def sha256_bytes(data):
    return hashlib.sha256(data).hexdigest()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1 << 16), b''):
            h.update(chunk)
    return h.hexdigest()


def tree_of(root):
    '''root 下所有条目：/ 分隔的相对路径 -> sha256，目录记为 <dir>。'''
    tree = {}
    for p in sorted(root.rglob('*')):
        rel = p.relative_to(root).as_posix()
        tree[rel] = '<dir>' if p.is_dir() else sha256_file(p)
    return tree


def tree_of_entries(entries):
    '''由 (路径, 内容) 列表推出目录树（含隐含的父目录）。'''
    tree = {}
    for arc, data in entries:
        parts = arc.split('/')
        for k in range(1, len(parts)):
            tree['/'.join(parts[:k])] = '<dir>'
        tree[arc] = sha256_bytes(data)
    return dict(sorted(tree.items()))


def diff_trees(want, got):
    lines = []
    for k in sorted(set(want) | set(got)):
        if want.get(k) != got.get(k):
            lines.append('  %s: 期望 %s，实际 %s' % (k, want.get(k, '（无）'), got.get(k, '（无）')))
    return '\n'.join(lines[:30])


def volumes(pattern):
    names = sorted(p.name for p in OUT.glob(pattern))
    if len(names) < 2:
        raise RuntimeError('分卷数量不足（%d）：%s' % (len(names), pattern))
    return names


def add(open_name, group, files, tree, cases=None, **extra):
    entry = {'name': open_name, 'group': group, 'open': open_name, 'files': list(files)}
    if tree is not None:
        entry['tree'] = tree
    entry['cases'] = cases or ok_case()
    entry.update(extra)
    FIXTURES.append(entry)
    return entry


def ok_case():
    return [{'password': None, 'expect': ['OK']}]


def fail_case(*codes):
    return [{'password': None, 'expect': list(codes)}]


def pwd_cases(right, wrong_expect=('WRONG_PASSWORD',)):
    return [
        {'password': None, 'expect': ['NEED_PASSWORD']},
        {'password': PWD_WRONG, 'expect': list(wrong_expect)},
        {'password': right, 'expect': ['OK']},
    ]


# ---------- 原始内容 ----------

def build_payload(base):
    '''在 base/game 下生成固定内容（固定随机种子），返回 game 目录。'''
    rnd = random.Random(SEED)
    game = base / 'game'
    (game / 'empty_dir').mkdir(parents=True)
    (game / 'data').mkdir()
    (game / '日本語').mkdir()
    (game / 'start.txt').write_bytes('GalAether fixture: start\n'.encode('utf-8'))
    (game / 'zero.bin').write_bytes(b'')
    lines = ['*label%04d [msg id=%d value=%06d]\n' % (i, i, rnd.randint(0, 999999)) for i in range(1500)]
    (game / 'data' / 'script.ks').write_bytes(''.join(lines).encode('utf-8'))
    (game / 'data' / 'bgm.bin').write_bytes(rnd.randbytes(200 * 1024))
    (game / '日本語' / 'セーブ.dat').write_bytes(rnd.randbytes(4 * 1024))
    for p in sorted(game.rglob('*'), reverse=True) + [game]:
        os.utime(p, (FIXED_MTIME, FIXED_MTIME))
    return game


# ---------- 打包 ----------

def sz_add(archive, inputs, cwd, *switches):
    must([SEVEN_ZIP, 'a', '-bd', '-y'] + list(switches) + [archive] + list(inputs), cwd)


def rar_add(archive, inputs, cwd, *switches):
    must([RAR, 'a', '-idq', '-y', '-r'] + list(switches) + [archive] + list(inputs), cwd)


def check_sig(name, sig):
    head = (OUT / name).read_bytes()[:len(sig)]
    if head != sig:
        raise RuntimeError('%s 的文件头不对：%r' % (name, head))


def try_rar4(stem, inputs, cwd, *switches):
    '''WinRAR 7.x 已不能创建 RAR4；做不出来就记入 skipped。成功返回 (首卷名, 全部文件)。'''
    code, out = run([RAR, 'a', '-idq', '-y', '-r', '-ma4'] + list(switches)
                    + [OUT / (stem + '.rar')] + list(inputs), cwd)
    made = sorted(p.name for p in OUT.glob(stem + '.*'))
    first = next((n for n in made if n.endswith('.part1.rar')), stem + '.rar')
    reason = None
    if code != 0:
        reason = 'Rar.exe 返回 %d：%s' % (code, out.strip()[-300:])
    elif first not in made:
        reason = '没有生成文件'
    elif (OUT / first).read_bytes()[:len(RAR4_SIG)] != RAR4_SIG:
        reason = '生成的不是 RAR4（WinRAR 7.x 已不再支持创建 RAR4）'
    if reason:
        for n in made:
            (OUT / n).unlink()
        SKIPPED.append({'name': stem, 'reason': reason})
        return None
    return first, made


class RawNameZipInfo(zipfile.ZipInfo):
    '''按指定代码页写文件名，并且不打 UTF-8 标志，模拟日文/中文 Windows 打出的老 zip。'''

    def __init__(self, filename, encoding):
        super().__init__(filename, date_time=(2026, 12, 12, 0, 0, 0))
        self.raw_encoding = encoding
        self.compress_type = zipfile.ZIP_DEFLATED

    def _encodeFilenameFlags(self):
        return self.filename.encode(self.raw_encoding), self.flag_bits & ~0x800


def build_named_zip(name, encoding, entries):
    path = OUT / name
    with zipfile.ZipFile(path, 'w') as z:
        for arc, data in entries:
            z.writestr(RawNameZipInfo(arc, encoding), data)
    with zipfile.ZipFile(path, metadata_encoding=encoding) as z:
        infos = z.infolist()
        if [i.filename for i in infos] != [a for a, _ in entries]:
            raise RuntimeError(name + '：读回来的文件名不一致')
        if any(i.flag_bits & 0x800 for i in infos):
            raise RuntimeError(name + '：不应该带 UTF-8 标志')
    return tree_of_entries(entries)


# ---------- 用 7-Zip 交叉检查 ----------

def verify(entry, trees):
    target = OUT / entry['open']
    for case in entry['cases']:
        pw = case['password']
        sw = ['-p' + pw] if pw else []
        if case['expect'] == ['OK']:
            must([SEVEN_ZIP, 't', '-bd', '-y'] + sw + [target], WORK)
            tree_key = entry.get('tree')
            if tree_key in ('wrapped', 'flat'):
                dest = WORK / ('x_' + entry['name'])
                must([SEVEN_ZIP, 'x', '-bd', '-y', '-o' + str(dest)] + sw + [target], WORK)
                got = tree_of(dest)
                if got != trees[tree_key]:
                    raise RuntimeError('%s 解出来的内容不对：\n%s' % (entry['name'], diff_trees(trees[tree_key], got)))
                shutil.rmtree(dest)
        elif not (pw is None and 'NEED_PASSWORD' in case['expect']):
            code, out = run([SEVEN_ZIP, 't', '-bd', '-y'] + sw + [target], WORK)
            if code == 0:
                raise RuntimeError('%s 本应失败（密码：%s），7z 却校验通过' % (entry['name'], pw))


# ---------- 主流程 ----------

def main():
    if not SEVEN_ZIP.exists():
        raise RuntimeError('找不到 7-Zip：%s' % SEVEN_ZIP)
    have_rar = RAR.exists()
    if not have_rar:
        SKIPPED.append({'name': '*.rar', 'reason': '找不到 WinRAR：%s' % RAR})

    for d in (OUT, WORK):
        if d.exists():
            shutil.rmtree(d)
    OUT.mkdir(parents=True)
    WORK.mkdir(parents=True)

    game = build_payload(WORK)
    trees = {'wrapped': tree_of(WORK), 'flat': tree_of(game)}

    # 1) 普通包
    sz_add(OUT / 'plain.zip', ['game'], WORK, '-tzip', '-mcu=on')
    add('plain.zip', 'basic', ['plain.zip'], 'wrapped')
    sz_add(OUT / 'plain.7z', ['game'], WORK, '-t7z')
    add('plain.7z', 'basic', ['plain.7z'], 'wrapped')
    sz_add(OUT / 'flat.zip', ['*'], game, '-tzip', '-mcu=on')
    add('flat.zip', 'basic', ['flat.zip'], 'flat', note='没有外层文件夹')
    if have_rar:
        rar_add(OUT / 'rar5.rar', ['game'], WORK, '-ma5')
        check_sig('rar5.rar', RAR5_SIG)
        add('rar5.rar', 'basic', ['rar5.rar'], 'wrapped')
        r4 = try_rar4('rar4', ['game'], WORK)
        if r4:
            add(r4[0], 'basic', r4[1], 'wrapped')

    # 2) 分卷
    sz_add(OUT / 'split7z.7z', ['game'], WORK, '-t7z', SPLIT)
    v = volumes('split7z.7z.*')
    add(v[0], 'split', v, 'wrapped')
    sz_add(OUT / 'splitzip.zip', ['game'], WORK, '-tzip', '-mcu=on', SPLIT)
    v = volumes('splitzip.zip.*')
    add(v[0], 'split', v, 'wrapped')
    if have_rar:
        rar_add(OUT / 'splitrar5.rar', ['game'], WORK, '-ma5', SPLIT)
        v = volumes('splitrar5.part*.rar')
        check_sig(v[0], RAR5_SIG)
        add(v[0], 'split', v, 'wrapped')
        r4 = try_rar4('splitrar4', ['game'], WORK, SPLIT)
        if r4:
            add(r4[0], 'split', r4[1], 'wrapped')

    # 3) 带密码
    sz_add(OUT / 'pwd.7z', ['game'], WORK, '-t7z', '-p' + PWD, '-mhe=off')
    add('pwd.7z', 'password', ['pwd.7z'], 'wrapped', pwd_cases(PWD), note='只加密内容，文件名可见')
    sz_add(OUT / 'pwd_he.7z', ['game'], WORK, '-t7z', '-p' + PWD, '-mhe=on')
    add('pwd_he.7z', 'password', ['pwd_he.7z'], 'wrapped', pwd_cases(PWD), note='连文件名一起加密')
    sz_add(OUT / 'pwd_cjk.7z', ['game'], WORK, '-t7z', '-p' + PWD_CJK, '-mhe=off')
    add('pwd_cjk.7z', 'password', ['pwd_cjk.7z'], 'wrapped', pwd_cases(PWD_CJK), note='中文密码')
    sz_add(OUT / 'pwd_split7z.7z', ['game'], WORK, '-t7z', '-p' + PWD, SPLIT)
    v = volumes('pwd_split7z.7z.*')
    add(v[0], 'password', v, 'wrapped', pwd_cases(PWD), note='分卷加密码')
    sz_add(OUT / 'pwd_zipcrypto.zip', ['game'], WORK, '-tzip', '-mcu=on', '-p' + PWD, '-mem=ZipCrypto')
    add('pwd_zipcrypto.zip', 'password', ['pwd_zipcrypto.zip'], 'wrapped',
        pwd_cases(PWD, ('WRONG_PASSWORD', 'CORRUPT')), note='传统 zip 加密，错误密码可能只表现为数据损坏')
    sz_add(OUT / 'pwd_aes.zip', ['game'], WORK, '-tzip', '-mcu=on', '-p' + PWD, '-mem=AES256')
    add('pwd_aes.zip', 'password', ['pwd_aes.zip'], 'wrapped', pwd_cases(PWD))
    if have_rar:
        rar_add(OUT / 'pwd_rar5.rar', ['game'], WORK, '-ma5', '-p' + PWD)
        add('pwd_rar5.rar', 'password', ['pwd_rar5.rar'], 'wrapped', pwd_cases(PWD))
        rar_add(OUT / 'pwd_rar5_hp.rar', ['game'], WORK, '-ma5', '-hp' + PWD)
        add('pwd_rar5_hp.rar', 'password', ['pwd_rar5_hp.rar'], 'wrapped', pwd_cases(PWD), note='连文件名一起加密')
        rar_add(OUT / 'pwd_rar5_cjk.rar', ['game'], WORK, '-ma5', '-p' + PWD_CJK)
        add('pwd_rar5_cjk.rar', 'password', ['pwd_rar5_cjk.rar'], 'wrapped', pwd_cases(PWD_CJK), note='中文密码')
        r4 = try_rar4('pwd_rar4', ['game'], WORK, '-p' + PWD)
        if r4:
            add(r4[0], 'password', r4[1], 'wrapped', pwd_cases(PWD, ('WRONG_PASSWORD', 'CORRUPT')))

    # 4) 损坏 / 缺卷 / 不是压缩包
    data = bytearray((OUT / 'plain.7z').read_bytes())
    mid = len(data) // 3
    for i in range(16):
        data[mid + i] ^= 0xFF
    (OUT / 'corrupt.7z').write_bytes(bytes(data))
    add('corrupt.7z', 'broken', ['corrupt.7z'], None, fail_case('CORRUPT'), note='中间 16 字节被改坏')

    sz_add(OUT / 'missing_mid7z.7z', ['game'], WORK, '-t7z', SPLIT)
    v = volumes('missing_mid7z.7z.*')
    if len(v) < 3:
        raise RuntimeError('missing_mid7z 分卷少于 3 卷，没法删中间那卷')
    (OUT / v[1]).unlink()
    add(v[0], 'broken', [n for n in v if n != v[1]], None, fail_case('MISSING_VOLUME'), missingVolume=v[1])

    sz_add(OUT / 'missing_tail7z.7z', ['game'], WORK, '-t7z', SPLIT)
    v = volumes('missing_tail7z.7z.*')
    (OUT / v[-1]).unlink()
    add(v[0], 'broken', v[:-1], None, fail_case('MISSING_VOLUME', 'CORRUPT'), missingVolume=v[-1])

    (OUT / 'not_archive.7z').write_bytes(('this is not an archive\n' * 180).encode('ascii'))
    add('not_archive.7z', 'broken', ['not_archive.7z'], None, fail_case('NOT_ARCHIVE'), note='扩展名是 7z，内容是纯文本')

    if have_rar:
        raw = (OUT / 'rar5.rar').read_bytes()
        (OUT / 'truncated.rar').write_bytes(raw[:len(raw) * 6 // 10])
        add('truncated.rar', 'broken', ['truncated.rar'], None, fail_case('CORRUPT'), note='只保留前 60%')
        rar_add(OUT / 'missing_tail_rar5.rar', ['game'], WORK, '-ma5', SPLIT)
        v = volumes('missing_tail_rar5.part*.rar')
        (OUT / v[-1]).unlink()
        add(v[0], 'broken', v[:-1], None, fail_case('MISSING_VOLUME'), missingVolume=v[-1])

    # 5) 老式编码文件名（没有 UTF-8 标志）
    rnd = random.Random(SEED + 1)
    if 0x5C not in '表示'.encode('cp932') or 0x5C not in 'ソ'.encode('cp932'):
        raise RuntimeError('cp932 编码自检失败')
    sjis_entries = [
        ('game/start.txt', b'sjis fixture\n'),
        ('game/表示.dat', b'second byte of the first char is 0x5C\n'),
        ('game/ソフト.txt', b'katakana so is also 0x5C\n'),
        ('game/日本語/セーブ.dat', rnd.randbytes(1024)),
    ]
    trees['sjis'] = build_named_zip('sjis.zip', 'cp932', sjis_entries)
    add('sjis.zip', 'encoding', ['sjis.zip'], 'sjis', ok_case(), encoding='cp932', namesKnownIssue=True,
        note='日文 Windows 打的老 zip，含第二字节为 0x5C 的字')
    gbk_entries = [
        ('game/start.txt', b'gbk fixture\n'),
        ('game/说明.txt', b'readme\n'),
        ('game/中文/存档.dat', rnd.randbytes(1024)),
    ]
    trees['gbk'] = build_named_zip('gbk.zip', 'gbk', gbk_entries)
    add('gbk.zip', 'encoding', ['gbk.zip'], 'gbk', ok_case(), encoding='gbk', namesKnownIssue=True,
        note='中文 Windows 打的老 zip')

    # 6) 危险路径（想跳出解压目录的条目）
    unsafe_entries = [
        ('ok.txt', b'safe entry\n'),
        ('../evil.txt', b'evil\n'),
        ('safe/../../evil2.txt', b'evil2\n'),
    ]
    with zipfile.ZipFile(OUT / 'unsafe.zip', 'w') as z:
        for arc, payload in unsafe_entries:
            z.writestr(zipfile.ZipInfo(arc, date_time=(2026, 12, 12, 0, 0, 0)), payload)
    with zipfile.ZipFile(OUT / 'unsafe.zip') as z:
        if z.namelist() != [a for a, _ in unsafe_entries]:
            raise RuntimeError('unsafe.zip 里的路径被改掉了')
    trees['unsafe'] = {'ok.txt': sha256_bytes(b'safe entry\n')}
    add('unsafe.zip', 'unsafe', ['unsafe.zip'], 'unsafe', ok_case(), treeExact=False, expectSkippedUnsafe=2,
        mustExist=['ok.txt'], mustNotExist=['../evil.txt', '../evil2.txt', 'evil.txt', 'evil2.txt'])

    # 7) 交叉检查
    for entry in FIXTURES:
        verify(entry, trees)
        print('  通过：' + entry['name'])

    tools = {'sevenZip': first_line(SEVEN_ZIP)}
    if have_rar:
        tools['rar'] = first_line(RAR)
    manifest = {
        'version': 1,
        'generator': 'archive7z/tools/make_fixtures.py',
        'seed': SEED,
        'passwords': {'right': PWD, 'cjk': PWD_CJK, 'wrong': PWD_WRONG},
        'tools': tools,
        'trees': trees,
        'fixtures': FIXTURES,
        'skipped': SKIPPED,
    }
    text = json.dumps(manifest, ensure_ascii=True, indent=2) + '\n'
    with open(OUT / 'manifest.json', 'w', encoding='ascii', newline='\n') as f:
        f.write(text)

    sizes = {p.name: p.stat().st_size for p in OUT.iterdir()}
    total = sum(sizes.values())
    if total > MAX_TOTAL:
        raise RuntimeError('测试包总大小 %.2f MB 超过 8 MB 上限' % (total / 1048576))
    shutil.rmtree(WORK)
    print('完成：%d 个测试包，%d 个文件，共 %.2f MB；跳过 %d 个' % (len(FIXTURES), len(sizes), total / 1048576, len(SKIPPED)))
    for s in SKIPPED:
        print('  跳过 %s：%s' % (s['name'], s['reason']))


if __name__ == '__main__':
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding='utf-8', errors='replace')
    try:
        main()
    except Exception as e:
        print('出错：%s' % e, file=sys.stderr)
        print('工作目录保留在：%s' % WORK, file=sys.stderr)
        sys.exit(1)
