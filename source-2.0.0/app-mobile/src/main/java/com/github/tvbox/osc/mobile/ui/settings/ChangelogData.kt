package com.github.tvbox.osc.mobile.ui.settings

// git 提交记录，由 syncChangelog 任务生成，作为更新日志数据
object ChangelogData {
    data class Entry(val hash: String, val date: String, val message: String)

    val entries: List<Entry> = listOf(
        Entry("9c557f3", "2026-12-30", "merge: sync upstream Koreplay main (2982dacd), drop download stats reporting, decouple market plugin versions"),
    )
}
