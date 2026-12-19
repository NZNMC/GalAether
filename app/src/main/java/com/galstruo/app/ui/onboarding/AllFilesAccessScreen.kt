package com.galstruo.app.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galstruo.app.ui.components.pressScale
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 应用申请的旧式存储权限。
 *
 * targetSdk 降到 28 之后（为了能在应用自己的目录里运行引擎程序），
 * 所有安卓版本都走旧式存储：只要用户在系统弹窗里点「允许」，
 * 就能按真实路径读写手机存储，不再依赖「所有文件访问」开关。
 */
val STORAGE_PERMISSIONS: Array<String> = arrayOf(
    Manifest.permission.READ_EXTERNAL_STORAGE,
    Manifest.permission.WRITE_EXTERNAL_STORAGE,
)

/**
 * 现在能不能按真实路径读写手机存储。
 *
 * 两种情况都算：
 * 1. 读、写两项旧式存储权限都已允许（正常情况）
 * 2. 安卓 11+ 上用户之前打开过「所有文件访问」（从老版本升级上来的用户）
 */
fun hasStorageAccess(context: Context): Boolean {
    val legacyGranted = STORAGE_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    if (legacyGranted) return true
    return Build.VERSION.SDK_INT >= 30 &&
        runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
}

/** Compose 拿到的 Context 可能被包了好几层，一层层拆开找到 Activity */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 首次启动时引导存储授权（问题 8）。
 *
 * ## 这个权限到底用来干什么（页面上的文案必须诚实）
 * 1. **解压游戏**：内置引擎（KRKR / ONS 等）是原生程序，只认真实文件路径，
 *    读不了 content:// 地址。没有权限就只能解到应用私有目录。
 * 2. **扫描游戏目录**：游戏库的「扫描」要遍历用户指定的文件夹。
 * 3. **读取存储卡 / 下载目录里的游戏**：同上。
 *
 * 除此之外的功能（首页、搜索、详情、收藏同步）都不需要它，
 * 所以这个页面**必须可跳过**。
 *
 * ## 被永久拒绝之后
 * 用户拒绝过并选了「不再询问」（或者系统替他这么做了）之后，
 * 再申请时系统会直接返回拒绝、不弹窗。这时按钮改成「去系统设置开启」，
 * 交给 [onOpenSettings] 打开本应用的设置页。
 *
 * @param onDone 用户已处理（授权成功 / 明确跳过），都要走这里
 * @param onOpenSettings 打开本应用的系统设置页（权限被永久拒绝时用）
 */
@Composable
fun AllFilesAccessScreen(
    onDone: (granted: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current

    // 当前是否已经拿到权限（用户从系统设置返回后要立刻反映出来）
    var granted by remember { mutableStateOf(hasStorageAccess(context)) }

    // 系统已经不肯再弹窗了（拒绝过 + 不再询问）
    var permanentlyDenied by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        granted = hasStorageAccess(context)
        if (!granted) {
            // 拒绝之后如果系统连「解释原因」都不让了，说明以后不会再弹窗
            val activity = context.findActivity()
            permanentlyDenied = activity != null && STORAGE_PERMISSIONS.none { perm ->
                ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }
        }
    }

    // 从系统设置返回时刷新 —— 这时已经不是首次组合，remember 的初值是旧的
    LifecycleResumeEffect(Unit) {
        granted = hasStorageAccess(context)
        onPauseOrDispose { }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // ---- 图标 ----
            Box(
                Modifier
                    .size(96.dp)
                    .background(
                        if (granted) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = if (granted) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.size(44.dp),
                )
            }

            Spacer(Modifier.height(Sp.section))

            Text(
                if (granted) "已经可以读取手机存储" else "让引擎找到你的游戏",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(Sp.item))

            Text(
                when {
                    granted -> "游戏可以解压到你选的文件夹，引擎也能读到存储卡上的游戏。"
                    permanentlyDenied -> "存储权限之前被拒绝了，系统不会再弹出询问。" +
                        "请点下面的按钮，在「权限」里允许「存储」或「文件和媒体」。"
                    else -> "下面三件事需要「存储」权限，其余功能完全不受影响："
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.35f,
            )

            // ---- 三条用途（只在未授权时显示）----
            if (!granted) {
                Spacer(Modifier.height(Sp.section))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            com.galstruo.app.ui.theme.Radius.continuous(16.dp),
                        )
                        .padding(Sp.gutter),
                    verticalArrangement = Arrangement.spacedBy(Sp.item),
                ) {
                    PermissionReason(
                        "解压游戏",
                        "内置引擎（KRKR / ONS 等）是原生程序，只认真实文件路径。",
                    )
                    PermissionReason(
                        "扫描游戏目录",
                        "游戏库的「扫描」要遍历你指定的文件夹，才能把游戏列出来。",
                    )
                    PermissionReason(
                        "读取存储卡游戏",
                        "放在存储卡或下载目录里的游戏同样需要它。",
                    )
                }
            }

            Spacer(Modifier.height(Sp.gutter))

            Text(
                if (!granted) {
                    "不授权也能正常使用：首页、搜索、详情、收藏同步都不需要它。" +
                        "只是解压和扫描本地游戏会受限，之后可以在「设置」里随时补开。"
                } else {
                    "应用不会上传你的任何文件，也不会读取与游戏无关的内容。"
                },
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                lineHeight = AppText.metaTiny.lineHeight * 1.3f,
            )
        }

        // ---- 底部按钮 ----
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            if (!granted) {
                Button(
                    onClick = {
                        if (permanentlyDenied) onOpenSettings() else launcher.launch(STORAGE_PERMISSIONS)
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressScale(),
                ) {
                    Text(
                        if (permanentlyDenied) "去系统设置开启" else "允许访问存储",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(Sp.item))
                OutlinedButton(
                    onClick = { onDone(false) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text("稍后再说", fontWeight = FontWeight.Medium)
                }
            } else {
                Button(
                    onClick = { onDone(true) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressScale(),
                ) {
                    Text("开始使用", fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(Sp.base))
            Text(
                "此权限仅用于读写游戏文件，可在 系统设置 → 应用 → GalAether → 权限 中随时撤销",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 一条用途说明：小圆点 + 标题 + 一句话解释 */
@Composable
private fun PermissionReason(title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Spacer(Modifier.width(Sp.item))
        Column {
            Text(
                title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                body,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = AppText.meta.lineHeight * 1.3f,
            )
        }
    }
}
