package com.galstruo.app.ui.onboarding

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galstruo.app.ui.components.pressScale
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 首次启动时引导「所有文件访问」授权。
 *
 * ## 用户的需求（问题 8）
 * > 做软件第一次打开自动向系统申请所有文件访问
 *
 * ## 这个权限到底用来干什么（页面上的文案必须诚实）
 * 它**不是**为了下载 —— 下载走的是用户自己选的目录（SAF）或应用私有目录，
 * 不需要它。它真正卡住的是三件具体的事：
 *
 * 1. **KRKR / ONS 归档解压**：这两个引擎是**原生代码**，只认真实文件路径，
 *    读不了 `content://` URI。没有权限就只能解到应用私有目录，
 *    而模拟器（吉里吉里2 / ONS）根本找不到那里 → 用户看到"解压成功但游戏不在列表里"。
 * 2. **扫描已安装的模拟器游戏**：`GameScanner` 要遍历
 *    `/storage/emulated/0/Kirikiroid2` 这类目录，读不到就是空列表。
 * 3. **读取 SD 卡上的游戏**：同上。
 *
 * 除此之外全部功能（首页、搜索、详情、网盘下载、收藏、同步）都不需要它。
 * 所以这个页面**必须可跳过**，而且要说清"不授权会失去什么"而不是
 * "不授权就不能用" —— 后者是假的。
 *
 * ## 为什么是独立一页而不是弹窗
 * 系统那个 `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` 页面**覆盖全屏**，
 * 用户回来时如果只有一个弹窗，他不知道自己刚才做了什么、也没看到"可以稍后再说"。
 * 独立页可以承载解释 + 两个明确出口。
 *
 * ## 为什么不在 onCreate 里直接 startActivity
 * 冷启动时立刻跳系统设置，用户会看到应用闪一下就进了设置页 ——
 * 完全不知道是谁、为什么。必须先有自己的解释页。
 *
 * @param onDone 用户已处理（授权成功 / 明确跳过 / 系统不支持），都要走这里
 * @param onOpenSettings 拉起系统授权页
 */
@Composable
fun AllFilesAccessScreen(
    onDone: (granted: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    // 当前是否已经拿到权限（用户从系统设置返回后要立刻反映出来）
    var granted by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < 30 ||
                android.os.Environment.isExternalStorageManager()
        )
    }

    // 从系统设置返回时刷新 —— 用户点「去开启」→ 打开开关 → 返回，
    // 这时已经**不是首次组合**了，只用 remember 的初值会显示旧状态。
    LifecycleResumeEffect(Unit) {
        granted = android.os.Build.VERSION.SDK_INT < 30 ||
            android.os.Environment.isExternalStorageManager()
        onPauseOrDispose { }
    }

    // Android 10 及以下：分区存储还不存在，这个 Icon 也没必要展示，
    // 直接当成已具备能力（下面的文案会说明）
    val systemNeedsIt = android.os.Build.VERSION.SDK_INT >= 30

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
                if (!systemNeedsIt) {
                    "当前系统版本不需要额外授权，可以直接开始使用。"
                } else if (granted) {
                    "KRKR / ONS 归档会自动解压到模拟器目录，引擎也能读到 SD 卡上的游戏。"
                } else {
                    "下面三件事需要「所有文件访问」权限，其余功能完全不受影响："
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.35f,
            )

            // ---- 三条用途（只在未授权且系统需要时显示）----
            if (systemNeedsIt && !granted) {
                Spacer(Modifier.height(Sp.section))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            RoundedCornerShape(16.dp),
                        )
                        .padding(Sp.gutter),
                    verticalArrangement = Arrangement.spacedBy(Sp.item),
                ) {
                    PermissionReason(
                        "KRKR / ONS 解压",
                        "这两个引擎是原生程序，只认真实文件路径，读不了系统文件夹授权。",
                    )
                    PermissionReason(
                        "扫描模拟器游戏",
                        "要遍历 Kirikiroid2、ONS 这些目录才能把已装的游戏列出来。",
                    )
                    PermissionReason(
                        "读取 SD 卡游戏",
                        "存放在外置存储上的游戏同样需要它。",
                    )
                }
            }

            Spacer(Modifier.height(Sp.gutter))

            Text(
                if (systemNeedsIt && !granted) {
                    "不授权也能正常使用：首页、搜索、详情、网盘下载、收藏同步都不需要它。" +
                        "只是模拟器相关的功能会不可用，之后可以在「设置」里随时补开。"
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
            if (systemNeedsIt && !granted) {
                Button(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressScale(),
                ) {
                    Text("去开启权限", fontWeight = FontWeight.SemiBold)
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
                    onClick = { onDone(granted) },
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
                "此权限仅用于读写游戏文件，可在系统的「所有文件访问」页随时撤销",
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
