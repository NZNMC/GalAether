package com.galstruo.app.data.library

import com.galstruo.app.data.ymgal.GameDetail

/**
 * 汉化状态五态 —— 「汉化」两个字在中文圈其实指五种完全不同的东西。
 *
 * 这个枚举的存在本身就是需求证据:2DFan 就是用 `汉化 6401 / AI翻译 6157 /
 * 普通机翻 724 / 外挂机翻 18 / 部分汉化 17` 五个标签来区分的,
 * 并且专门做了「中文化」筛选器。月幕只有 `haveChinese: boolean`,完全不够。
 *
 * 推断逻辑见 [ChineseStatusEngine]。**永远允许用户手改**,改动存本地。
 */
enum class ChineseStatus(val label: String, val short: String) {
    /** 官方出过中文版(releases 里有 Chinese 语言的发行版) */
    OFFICIAL("官方中文", "官中"),

    /** 民间人工汉化组出品 */
    FAN_TRANSLATED("人工汉化", "汉化"),

    /** AI 翻译(近两年爆炸式增长,质量参差) */
    AI_TRANSLATED("AI 翻译", "AI"),

    /** 普通机翻(较老的机器翻译) */
    MACHINE("机翻", "机翻"),

    /** 只汉化了部分章节/路线 */
    PARTIAL("部分汉化", "部分"),

    /** 生肉,无中文 */
    NONE("无中文", "生肉"),
    ;

    val hasChinese: Boolean get() = this != NONE && this != PARTIAL

    companion object {
        fun fromName(name: String?): ChineseStatus? =
            entries.firstOrNull { it.name == name }

        /** 列表筛选里常用的几档(不含 PARTIAL,它是少数情况) */
        val filterable = listOf(OFFICIAL, FAN_TRANSLATED, AI_TRANSLATED, MACHINE, NONE)
    }
}

/**
 * 从月幕字段推断汉化状态。
 *
 * ## 三条判据
 * 1. `releases[].releaseLanguage` 含 Chinese **且** `releaseName` 不含"补丁/Patch"
 *    → 官方中文(官方把中文版作为独立发行版列出来);
 * 2. `haveChinese == true` 但没有官方中文发行版 → 民间汉化(是哪一种拿不到,标 FAN_TRANSLATED 并请用户确认);
 * 3. `haveChinese == false` → 生肉。
 *
 * 注意:这是**推断**,不是事实。所以 UI 上必须允许用户一键改,
 * 并且改完后写进 [LibraryEntry],以后永远以用户的说法为准。
 */
object ChineseStatusEngine {

    fun infer(detail: GameDetail): ChineseStatus {
        if (!detail.haveChinese) return ChineseStatus.NONE
        val official = detail.releases.orEmpty().any { r ->
            val lang = r.releaseLanguage.orEmpty()
            val isChinese = lang.contains("Chinese", true) || lang.contains("中文") ||
                lang.contains("簡体", true) || lang.contains("简体") || lang.contains("繁體", true)
            // 发行版名字里带"补丁"的是民间补丁,不是官方发行版
            val isPatch = r.releaseName.orEmpty().let {
                it.contains("补丁") || it.contains("patch", true) || it.contains("Patch")
            }
            isChinese && !isPatch
        }
        return if (official) ChineseStatus.OFFICIAL else ChineseStatus.FAN_TRANSLATED
    }

    /**
     * 从搜索结果的 `haveChinese` 布尔做粗判(列表页拿不到 releases)。
     * 进详情后会被 [infer] 覆盖成更准确的结论。
     */
    fun inferCoarse(haveChinese: Boolean): ChineseStatus =
        if (haveChinese) ChineseStatus.FAN_TRANSLATED else ChineseStatus.NONE
}

/**
 * 附属资源类型 —— 本体/补丁/存档/攻略永远该在一起。
 *
 * 2DFan 的做法是条目页固定列 `下载: 存档 · AI · 其他`,并把攻略有无单独标注。
 * 我们照这个思路建本地清单:一部游戏一张清单,每项带版本与来源。
 * **不搬运文件、不自动下载**,只记链接与备注 —— 这是「指路人」定位的技术落点。
 */
enum class AttachmentKind(val label: String) {
    BODY("本体"),
    CHINESE_PATCH("汉化补丁"),
    UNCENSOR_PATCH("无码补丁"),
    SAVE("全 CG 存档"),
    GUIDE("攻略"),
    TRAINER("修改器"),
    OST("原声带"),
    EXTRA("特典/其他"),
    ;

    companion object {
        fun fromName(name: String?): AttachmentKind =
            entries.firstOrNull { it.name == name } ?: EXTRA
    }
}

/**
 * 一条附属资源记录。
 *
 * @param targetVersion 该补丁/存档适用的本体版本(自由文本,如 "v1.2" / "2023-06 版")
 * @param note 备注(例如「先装本体再覆盖补丁」「必须先走 A 线」)
 */
data class Attachment(
    val id: String = "",
    val gid: Long = 0,
    val kind: String = AttachmentKind.EXTRA.name,
    val title: String = "",
    val url: String = "",
    val targetVersion: String = "",
    val note: String = "",
    /** 剧透级别:0 安全 1 轻微 2 严重(攻略类必填) */
    val spoilerLevel: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val kindEnum: AttachmentKind get() = AttachmentKind.fromName(kind)
}
