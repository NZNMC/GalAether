package com.galstruo.app.core

/**
 * 法律文本的版本与入口常量。
 *
 * ## 为什么需要版本号
 *
 * 「用户同意过协议」这句话在法律上不完整。完整的事实是三元组：
 *
 * ```
 *     某个用户 + 在某个时间 + 同意了某一版协议
 * ```
 *
 * 只要协议内容发生实质变化（尤其是 **责任范围、用户义务** 这类条款），
 * 旧版本的同意就不能覆盖新版本 —— 必须重新取得同意。
 * [CONSENT_VERSION] 就是这个「版本」的唯一来源：
 *
 * - 应用启动时比较 `uiSettings.legalAcceptedVersion` 与它
 * - 不相等 → 重新展示 [com.galstruo.app.ui.screens.LegalConsentScreen]
 * - 相等 → 已经同意过当前版本，直接进主界面
 *
 * ## 什么时候必须 +1
 *
 * **必须**（实质条款变化，必须重新同意）：
 * - 用户义务增加（例如新增禁止行为）
 * - 开发者责任范围缩小（例如新增免责项）
 * - 争议解决方式变化（管辖法院、仲裁条款）
 * - 新增需要用户授权的事项
 *
 * **不必须**（可以只更新文档、不改版本号）：
 * - 错别字、排版
 * - 联系方式变更
 * - 新增对用户**更有利**的说明
 * - 第三方许可清单的机械更新（组件增减不影响条款本身）
 *
 * ## 版本号与文档版本号的关系
 *
 * 两者不是一回事，不要混用：
 * - `docs/legal/` 下各文档顶部的「文档版本 v1.0」是**文档自身的版本**
 * - 这里的 [CONSENT_VERSION] 是**需要用户确认的协议版本**
 *
 * 一次实质修改会同时提升两者，但只有这里的值决定要不要重新弹窗。
 */
object Legal {

    /**
     * 当前需要用户确认的协议版本。
     *
     * ## 历史
     * - `1`（首版）：初版五份文档（免责声明 / 用户协议 / 隐私政策 /
     *   第三方开源许可 / 开源说明）+ 权利人投诉指引（DMCA.md）。
     *   同时引入首启强制同意。
     *
     * **提升此值时，请在上一行补一条历史记录。**
     */
    const val CONSENT_VERSION: Int = 1

    /**
     * 首启同意页展示的文档清单，按**建议阅读顺序**排列。
     *
     * 为什么是这 4 份而不是全部 6 份：
     * 首启页面的目标是让用户在**可接受的时长内**真正读完与自身权利义务
     * 直接相关的部分。`THIRD_PARTY_LICENSES.md`（39KB，589 行的组件清单）
     * 和 `OPEN_SOURCE.md`（GPL 义务说明）读起来极长，且其主要读者是
     * **再分发者**而非普通用户 —— 它们在设置页的法律入口里完整提供，
     * 首启页只给链接。
     *
     * 但 `DISCLAIMER` / `TERMS` / `PRIVACY` / `DMCA` 这 4 份必须在首启页
     * **全文可见且必须滑到底**，因为它们是用户"放弃/承担了什么"的依据。
     */
    val CONSENT_DOCS: List<String> = listOf(
        "DISCLAIMER.md",
        "TERMS.md",
        "PRIVACY.md",
        "DMCA.md",
    )

    /**
     * 首启页底部补充说明里提到的、本页不展开但可查的文档。
     */
    val EXTRA_DOCS: List<String> = listOf(
        "THIRD_PARTY_LICENSES.md",
        "OPEN_SOURCE.md",
    )

    /**
     * 判断当前设置是否已经同意了**当前版本**的协议。
     *
     * 逻辑刻意做得很窄：
     * - 时间戳为 0 → 没同意过（新装 / 清数据）
     * - 版本不等于当前版 → 需要重新同意（协议升级过）
     *
     * @param acceptedAt 本机记录的同意时间戳，0 = 从未同意
     * @param acceptedVersion 本机记录的同意版本
     */
    fun isAccepted(acceptedAt: Long, acceptedVersion: Int): Boolean =
        acceptedAt > 0L && acceptedVersion >= CONSENT_VERSION
}
