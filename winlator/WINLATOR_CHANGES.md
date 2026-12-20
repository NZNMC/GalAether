# Changes to Winlator (modification notice)

License: upstream Winlator is licensed LGPL-2.1. As permitted by LGPL-2.1 section 3,
GalAether distributes this copy under the GNU General Public License version 2
(GPL-2.0, see ../LICENSE), the same license as the rest of the project. Third-party
code and prebuilt libraries inside this module keep their own licenses (see
THIRD_PARTY_LICENSES.md section 2.9).

Upstream: https://github.com/brunodev85/winlator-app
Base commit: ecd5ab2980de79eb955621cef26a3b4672013875
Copied: app/src/main/{java,res,cpp,jniLibs} into winlator/src/main/.
Not copied: app/src/main/assets (shipped as a separately downloaded runtime pack).

All modifications made by GalAether (2026-12, version 1.7.4):

1. AndroidManifest.xml: rewritten as a library manifest. Removed MainActivity and its
   LAUNCHER intent filter, removed application-level attributes, added
   android:process=":winlator" to all activities and the service, renamed the
   FileProvider class and authority.
2. res/xml/file_paths.xml renamed to res/xml/winlator_file_paths.xml (avoid clash
   with the host app resource of the same name). Content unchanged.
3. java/com/winlator/core/FileUtils.java: FileProvider authority
   "com.winlator.FileProvider" -> activity.getPackageName() + ".winlator.fileprovider".
4. Added java/com/winlator/WinlatorFileProvider.java (new file, empty FileProvider subclass).
5. Build: new winlator/build.gradle.kts (Android library, NDK 28, compileSdk 37)
   replacing upstream app/build.gradle; new consumer-rules.pro.
6. cpp/winlator/include/{time_utils.h,string_utils.h,events.h,file_utils.h,mat4.h,
   ring_buffer.h}: added explicit standard #include lines right after the include
   guard (NDK r28 clang rejects implicit function declarations). No logic changed.
7. cpp/gladiorenderer/include/stb_dxt.h: added #include <string.h> inside the
   STB_DXT_IMPLEMENTATION section (memcpy; NDK r28 clang rejects implicit
   function declarations). No logic changed.
8. java: ExternalControllerBindingsActivity, InputControlsFragment, widget/LogView,
   widget/SeekBar: theme attributes colorAccent/colorError now referenced as
   androidx.appcompat.R.attr.*, colorPrimarySurface as
   com.google.android.material.R.attr.* (host build uses non-transitive R classes).
   No logic changed.
9. java: ContainerDetailFragment, ContainerFileManagerFragment (2 places), ContainersFragment,
   ControlsEditorActivity, MainActivity, ShortcutsFragment, winhandler/TaskManagerDialog,
   XServerDisplayActivity: switch statements on R.id.* converted to equivalent if/else
   chains (R ids are not compile-time constants in a library module). Fall-through
   cases merged with ||, default branches became the final else. No logic changed.
10. Added java/com/winlator/core/NativeLibExtractor.java (new file). Earlier host APKs kept
   native libraries uncompressed inside the APK (extractNativeLibs=false), so
   nativeLibraryDir held no real files. Since 1.7.7 they are stored deflated
   (useLegacyPackaging=true); the helper reads them from the APK either way. The helper copies the 11 libraries that must
   exist on disk (libc++_shared, the 4 adrenotools hook libraries, libpulseaudio and its
   5 dependencies) out of the APK into filesDir/winlator_lib, once per installed build.
   xenvironment/components/PulseAudioComponent.java and VortekRendererComponent.java now
   take that directory from NativeLibExtractor.getLibDir() instead of
   getApplicationInfo().nativeLibraryDir. No other logic changed.
11. Added java/com/winlator/core/AssetSource.java (new file). Winlator's large assets are
   not bundled in the host APK; they come from a separately downloaded runtime pack unpacked
   into filesDir/winlator_assets. AssetSource opens/lists/sizes an asset path from that
   directory first and falls back to the APK AssetManager.
   core/FileUtils (read, readString, copy, getSize, isDirectory), core/TarCompressorUtils
   (extract from asset), core/ZipUtils (extract from asset), core/ImageUtils
   (getBitmapFromAsset), ControlsEditorActivity (icon list and icons), widget/InputControlsView
   (getIcon) and inputcontrols/InputControlsManager (copyAssetProfilesIfNeeded) now read
   through AssetSource instead of getAssets(). FileUtils.readString(Context,String) returns
   null instead of throwing when the asset is missing. In ControlsEditorActivity the catch of
   IOException around the icon list became NumberFormatException (AssetSource.list does not
   throw IOException).
   XServerDisplayActivity.extractWinComponentFiles() and WineUtils.overrideWinComponentDlls()
   now return early when wincomponents/wincomponents.json is absent (wincomponents are not
   shipped). No other logic changed.
12. core/FileUtils gained readString(Context, String assetFile, String fallback), which returns
   the fallback when the asset is missing from both the runtime pack and the APK. Callers that
   parse runtime-pack JSON now use it, so a missing file no longer passes null into
   JSONObject/JSONArray (that threw NullPointerException, which the existing JSONException
   handlers did not catch):
   - fallback "[]" (treated as an empty list): box64/Box64EditPresetDialog (box64/env_vars.json),
     SettingsFragment (wine_debug_channels.json), winhandler/GamepadHandler (gamepad_models.json),
     widget/GPUCardAdapter (gpu_cards.json).
   - fallback "" (parse fails with JSONException and the existing handler skips the step):
     container/ContainerManager (common_dlls.json), core/WineStartMenuCreator
     (wine_startmenu.json), core/WineThemeManager (wallpapers/<id>/config.json).
   No other logic changed.
13. xenvironment/RootFSInstaller gained isInstallNeeded(Context) and
   installIfNeededHeadless(Context, IntConsumer): a blocking install of rootfs.tzst with no
   Activity or dialog, for one-tap launch from a background thread. It returns false when the
   runtime pack is not ready and reports 0-100 progress to the optional callback. SettingsFragment
   gained a resetPreferenceVersions(Context) overload; the AppCompatActivity version now calls it.
   container/ContainerManager gained EXTRA_GALAETHER_DEFAULT and getOrCreateDefaultContainer(),
   which returns the container tagged with that extra, else the first existing container, else
   creates one named "GalAether" with the default settings, the fallback CPU list and all
   wincomponents off (FALLBACK_WINCOMPONENTS, because wincomponents are not shipped).
   XServerDisplayActivity now shows a toast and finishes when container_id does not match any
   container, instead of throwing NullPointerException. The original install() and
   installIfNeeded(MainActivity) paths are unchanged. No other logic changed.
14. Package path: core/AppUtils.INTERNAL_STORAGE is now /data/data/com.galstruo.app/storage
   instead of /data/data/com.winlator/storage. The native headers winlator/include/winlator.h
   (APP_CACHE_DIR), gladiorenderer/include/gladio.h (X11_SERVER_PATH) and
   vortekrenderer/include/vortek.h (VORTEK_SERVER_PATH) now use com.galstruo.app instead of
   com.winlator, because this module runs inside the GalAether app package (applicationId
   com.galstruo.app). The paths are otherwise unchanged. No other logic changed.
15. xenvironment/RootFSInstaller gained ensureRtLink(Context), which creates the symlink
   filesDir/rt -> rootfs (relative target). The runtime packs shipped by GalAether are modified:
   every /data/data/com.winlator/files/rootfs inside them is replaced with the same-length
   /data/data/com.galstruo.app/files/rt, and this link makes that path resolve to the rootfs.
   installIfNeededHeadless now calls ensureRtLink first and returns false when the link cannot
   be created. No other logic changed.
16. XServerDisplayActivity and xserver_menu: per-executable VirGL desktop or Zink
    alternatives for black windows with the existing WineD3D runtime. Invalidate
    incomplete graphics installs and defer caching until extraction succeeds.
17. GalGamepad and XServerDisplayActivity: optional per-title visual novel gamepad
    mappings with pointer motion and input release on disconnect, pause or focus loss.
18. XServerDisplayActivity and GLRenderer: wait for the shared EGL context before
    starting guest components. Direct launches prefer VirGL with built-in WineD3D,
    with an installation fallback to Gladio. Repair a missing libGL loader link.
    Keep per-game windowed, Zink and Gladio choices. Add an in-game menu shortcut.
19. Gladio and VirGL: preserve guest read/draw bindings across presentation and
    refresh reused resources. Keep the last flush when coalescing repeated blits.
20. X11 and renderer: notify the visible window after an offscreen copy, avoid
    freeing borrowed textures, and accept full CPU frames after GL presentation.
21. Direct EXE launches validate the actual Wine drive links and pass the working
    directory and file name as individual Box64 arguments. If WinHandler opens
    its own file manager during startup, retry the chosen file once via Wine start.
