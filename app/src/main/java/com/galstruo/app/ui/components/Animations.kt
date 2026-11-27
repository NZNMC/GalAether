package com.galstruo.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import com.galstruo.app.data.library.SpoilerGate

/**
 * 全 App 的动效只有 **4 个**(见 docs/UI设计规范.md §9),其余全部删掉:
 * 1. 行按压([pressScale],0.98,90ms 按下 / spring 抬起)
 * 2. 顶栏 scrim + 标题淡入(滚动位移直驱,见 OverlayTopBar)
 * 3. 筛选 chip 选中 100ms 变色
 * 4. 收藏星标 180ms(仅收藏)
 *
 * 已删除:`staggeredIn` 交错入场。原因:每次筛选都会重放,滚到底部时连续触发重组,
 * 既慢又抖 —— 而它并不能提供任何信息。列表的第一要求是"立刻出现"。
 */

/** 界面动画总开关(设置里可关):4 个动效全部退化到静止终态(不是"变快",是"不播") */
val LocalMotionEnabled = staticCompositionLocalOf { true }

/** 日文原名显示开关(设置里可开):开启后列表/卡片的主标题显示日文原名 */
val LocalShowJapaneseNames = staticCompositionLocalOf { false }

/** NSFW 内容显示开关(设置里可开,默认关):关闭时列表过滤限制级内容 */
val LocalShowNsfw = staticCompositionLocalOf { false }

/** 剧透闸门(全局下发,页面内可覆盖) */
val LocalSpoilerGate = staticCompositionLocalOf { SpoilerGate.SAFE }

/**
 * 按压缩放:手指按下轻微缩小,松开弹回。
 *
 * 只处理视觉缩放,不消费事件 —— 组件自带的点击/水波纹不受影响,列表滚动会自然取消。
 * 用 0.98 而不是 0.96:高密度列表里 4% 收缩已经足够可感,6% 会让整行像果冻。
 */
fun Modifier.pressScale(scale: Float = 0.98f): Modifier = composed {
    if (!LocalMotionEnabled.current) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val anim by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = if (pressed) {
            tween(90)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
        },
        label = "pressScale",
    )
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            waitForUpOrCancellation()
            pressed = false
        }
    }.graphicsLayer {
        scaleX = anim
        scaleY = anim
    }
}

/**
 * 选中时轻微放大(底部导航用)。
 *
 * 原来的 0.7 → 1.18 → 1.0 三段弹跳改单段 1.0 → 1.08 —— 三段弹跳在每次切页时都重放,
 * 切五个 tab 就是五次果冻,廉价感就来自这里。
 */
@Composable
fun BounceIcon(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    /** 选中态图标(M3 标准:未选中描边、选中实心);不传则选中与未选中同款 */
    selectedIcon: ImageVector? = null,
    tint: Color = Color.Unspecified,
) {
    val draw = if (selected && selectedIcon != null) selectedIcon else icon
    if (!LocalMotionEnabled.current) {
        Icon(draw, contentDescription, modifier, tint = tint)
        return
    }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        scale.animateTo(
            if (selected) 1.08f else 1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        )
    }
    Icon(
        draw,
        contentDescription,
        modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        tint = tint,
    )
}

/** 收藏星标:全 App 唯一允许的"性格"动作(180ms + 单程弹一下) */
@Composable
fun favoriteStarScale(favorited: Boolean): Float {
    if (!LocalMotionEnabled.current) return 1f
    val scale = remember { Animatable(1f) }
    LaunchedEffect(favorited) {
        if (favorited) {
            scale.animateTo(
                1.12f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            )
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        } else {
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy))
        }
    }
    return scale.value
}
