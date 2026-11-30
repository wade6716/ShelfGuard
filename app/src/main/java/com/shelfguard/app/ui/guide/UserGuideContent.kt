package com.shelfguard.app.ui.guide

data class GuideItem(
    val title: String,
    val tag: String? = null,
    val content: String,
    val steps: List<String> = emptyList(),
    val tips: List<String> = emptyList(),
    val warning: String? = null
)

data class GuideSection(
    val id: String,
    val title: String,
    val emoji: String,
    val subtitle: String,
    val items: List<GuideItem>
)

data class QuickScenario(
    val scenario: String,
    val action: String,
    val duration: String
)

object UserGuideContent {

    val quickScenarios = listOf(
        QuickScenario("正常今年商品录入", "对准条码 ➔ 盲打4位月日 (如 0612)", "~1 秒"),
        QuickScenario("去年商品录入", "对准条码 ➔ 输入6位年月 (如 250810)", "~1.5 秒"),
        QuickScenario("当天生鲜/烘焙", "对准条码 ➔ 点击键盘上方 [今天]", "~0.8 秒"),
        QuickScenario("同日期连续录入", "第一件输完 ➔ 后续扫码直点 [同上件]", "~0.5 秒"),
        QuickScenario("遇到不认识的新包装", "点击缩略图 ➔ 对准包装拍照 ➔ 点 [完成]", "~3 秒"),
        QuickScenario("扫错条码想要换货", "立即点击右上角红色的 [重选] 按钮", "~0.3 秒"),
        QuickScenario("日常临期巡检", "打开「巡检」➔ 进 🔴 立即下架 ➔ 看图快速核对处理", "~5 分钟")
    )

    val sections = listOf(
        GuideSection(
            id = "core",
            title = "核心使用方式",
            emoji = "💡",
            subtitle = "专为单手快速记录与日常盘点设计",
            items = listOf(
                GuideItem(
                    title = "数字盲打替代翻日历",
                    tag = "快速录入",
                    content = "不用繁琐地翻找日历弹窗，直接在数字键盘输入 4 位月日或 6 位年月日，输完即自动计算到期日并保存。"
                ),
                GuideItem(
                    title = "看图认货替代逐位核对条码",
                    tag = "直观找货",
                    content = "对比包装照片比核对一长串条形码更直观。\n日常巡检或翻找临期商品时，直接对照卡片上的实物图即可快速定位。"
                ),
                GuideItem(
                    title = "离线可用，联网自动同步",
                    tag = "数据安全",
                    content = "所有商品与批次记录都会优先保存在本地，没网或弱网环境下也能顺畅操作。\n登录账号并联网后，商品资料会自动在云端同步。"
                )
            )
        ),
        GuideSection(
            id = "scanner",
            title = "扫码与录入流程",
            emoji = "⚡",
            subtitle = "扫码 ➔ 确认商品 ➔ 录入日期 ➔ 自动保存",
            items = listOf(
                GuideItem(
                    title = "1. 扫码识别",
                    tag = "基础操作",
                    content = "打开应用默认进入「理货」页面，镜头对准商品条形码即可自动识别：",
                    steps = listOf(
                        "已收录商品：直接显示品名、货架分区与当前在架批次。",
                        "新商品：若未曾录入，可在下方直接点选常见保质期（如 7天 / 30天 / 6个月 / 仅到期日）快速建档。"
                    ),
                    tips = listOf(
                        "遇到细小条码，可轻点左下角 [1.0x] 切换放大倍数，或双指捏合缩放；",
                        "遇到暗处或背光，可点击右下角手电筒图标开启补光；",
                        "轻触画面任意位置可手动对焦。"
                    )
                ),
                GuideItem(
                    title = "2. 录入日期（3 种方式）",
                    tag = "录入技巧",
                    content = "识别商品后，可根据包装情况选择最顺手的方式：",
                    steps = listOf(
                        "键盘盲打（最常用）：今年生产的商品直接输入 4 位月日（如 5月18日输入 0518）；去年商品输入 6 位（如 251015）或先点年份标签；当天生产的点 [今天]；同批次连续录入点 [同上件]。",
                        "对准黄框自动识别：将包装上的清晰喷码日期对准屏幕中央黄色框，识别成功后会自动填入保存。",
                        "仅录到期日：包装上只标了到期日时，点击键盘上方 [产日 | 到期] 切换到到期日模式直接输入。"
                    )
                ),
                GuideItem(
                    title = "3. 拍照记录实物图",
                    tag = "看图找货",
                    content = "为商品保存直观的实物包装照片，方便后续查找核对：",
                    steps = listOf(
                        "扫码自动留图：初次扫码时会自动截取当前画面作为商品参考图。",
                        "手动拍照更新：点击商品缩略图即可查看大图；如需重拍，点击 [重新拍摄] 对准包装正面拍一张即可。",
                        "放大查看：在理货、巡检、台账或商品列表中，点击缩略图均可全屏放大查看包装细节。"
                    )
                ),
                GuideItem(
                    title = "4. 容错与防呆提醒",
                    tag = "安全保障",
                    content = "录入过程中若操作有误，可随时撤回或修改：",
                    steps = listOf(
                        "扫错商品：点击卡片右上角红色的 [重选] 按钮即可放弃当前商品重新扫码。",
                        "修改品名：点击商品名称旁的 ✎ 图标即可修改品名。",
                        "输错日期：保存后底部会弹出 4 秒提示条，点击 [撤销] 可立即撤回。",
                        "过期拦截：若输入的日期已经过期，系统会发出警报声并弹窗拦截确认，防止误录。"
                    )
                )
            )
        ),
        GuideSection(
            id = "dashboard",
            title = "临期分级巡检",
            emoji = "🛡️",
            subtitle = "按紧急程度分类检查与处理商品",
            items = listOf(
                GuideItem(
                    title = "三级预警自动分类",
                    tag = "巡检标准",
                    content = "「巡检」页面会自动把需要关注的批次分为三类：",
                    steps = listOf(
                        "🔴 立即下架：已到期或超过保质期，需及时清理下架。",
                        "🟠 临期预警：已进入临期提醒天数，建议重点关注并调整摆放位置。",
                        "🟡 促销打折：已达到预设的打折提醒天数，可贴折价标签加速消耗。"
                    )
                ),
                GuideItem(
                    title = "按分区查看与处理",
                    tag = "实战方法",
                    content = "巡检列表会按商品所在分区自动分组，走到对应区域后，结合实物图和剩余天数即可快速找到商品。"
                ),
                GuideItem(
                    title = "一键标记状态",
                    tag = "状态流转",
                    content = "处理完实物后，点击卡片下方对应按钮更新状态：",
                    steps = listOf(
                        "[已下架] / [立即下架]：标记为已下架，不再在待办中提醒。",
                        "[已售罄]：标记为已售完或已用完。",
                        "[贴折价签]：标记为正在折价处理，方便继续跟踪到期日。"
                    )
                )
            )
        ),
        GuideSection(
            id = "catalog",
            title = "商品管理与批量操作",
            emoji = "📦",
            subtitle = "商品资料维护、表格导入与预警设置",
            items = listOf(
                GuideItem(
                    title = "快捷建档与表格导入",
                    tag = "基础建档",
                    content = "扫码时会自动匹配常见商品条码资料；在「商品」页也可以点击右上角 [导入]，通过表格批量导入商品名称、分区和保质期。"
                ),
                GuideItem(
                    title = "调整保质期与预警天数",
                    tag = "规则配置",
                    content = "点击任意商品右侧的保质期按钮即可修改保质期或单独设置预警天数，原有实物照片会完整保留。"
                ),
                GuideItem(
                    title = "单件与批量删除",
                    tag = "批量管理",
                    content = "支持灵活清理不再使用的商品：",
                    steps = listOf(
                        "单件删除：点击商品进入编辑弹窗，点击 [删除商品] 并确认。",
                        "批量删除：点击顶部 [批量] 进入多选模式，勾选后点击红色 [删除] 按钮即可批量清理。"
                    )
                )
            )
        ),
        GuideSection(
            id = "backup",
            title = "数据备份与换机恢复",
            emoji = "🔄",
            subtitle = "商品、批次记录与实物照片完整打包迁移",
            items = listOf(
                GuideItem(
                    title = "导出备份",
                    tag = "数据导出",
                    content = "在「我的」页面中，点击 [导出备份]：",
                    steps = listOf(
                        "系统会将全部商品资料、批次记录以及已拍摄的实物照片打包成一个备份文件。",
                        "可将备份文件保存到手机文件夹、网盘或发送给新设备。"
                    )
                ),
                GuideItem(
                    title = "从备份包恢复",
                    tag = "换机迁移",
                    content = "更换设备或重装应用后：",
                    steps = listOf(
                        "将之前导出的备份文件复制到新手机。",
                        "在「我的」页面点击 [从备份包恢复] 并选择该文件。",
                        "等待数秒即可恢复全部商品、批次记录与照片。"
                    )
                )
            )
        ),
        GuideSection(
            id = "update",
            title = "版本更新",
            emoji = "🚀",
            subtitle = "自动检测新版本并保留本地数据升级",
            items = listOf(
                GuideItem(
                    title = "检查与安装新版本",
                    tag = "版本升级",
                    content = "打开应用时可自动检测新版本，也可在「我的」页面随时手动检查：",
                    steps = listOf(
                        "发现新版本时会弹出更新提示与说明，点击 [立即更新] 即可下载。",
                        "下载完成后点击 [立即安装] 覆盖升级，原有商品、批次与照片均会完整保留。"
                    ),
                    tips = listOf(
                        "在「我的」页面可随时开启或关闭启动自动检查，或点击 [检查新版本] 手动检查。"
                    )
                )
            )
        )
    )

    fun search(query: String): List<GuideItem> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val results = mutableListOf<GuideItem>()
        for (section in sections) {
            for (item in section.items) {
                if (item.title.contains(q, ignoreCase = true) ||
                    item.content.contains(q, ignoreCase = true) ||
                    item.steps.any { it.contains(q, ignoreCase = true) } ||
                    item.tips.any { it.contains(q, ignoreCase = true) }
                ) {
                    results.add(item)
                }
            }
        }
        return results
    }
}
