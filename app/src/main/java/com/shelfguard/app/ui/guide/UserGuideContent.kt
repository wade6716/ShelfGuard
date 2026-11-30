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
        QuickScenario("去年商品录入", "对准条码 ➔ 盲打6位年月 (如 250810)", "~1.5 秒"),
        QuickScenario("当天鲜奶/烘焙", "对准条码 ➔ 点击键盘上方 [今日生产]", "~0.8 秒"),
        QuickScenario("整箱同日期连扫", "第一件盲打 ➔ 后续商品扫码后直点 [同上一批]", "~0.5 秒"),
        QuickScenario("遇到不认识的新包装", "点击缩略图 ➔ 对准包装按白色大快门 ➔ 点 [完成]", "~3 秒"),
        QuickScenario("扫错条码想要换货", "立即点击右上角红色的 [重选] 按钮", "~0.3 秒"),
        QuickScenario("早间临期巡检", "打开“临期看板” ➔ 进 🔴 红色下架区 ➔ 看包装图秒抽下架", "~5 分钟整店")
    )

    val sections = listOf(
        GuideSection(
            id = "core",
            title = "核心理念与操作逻辑",
            emoji = "💡",
            subtitle = "专为单手高频移动理货打造的三个核心原则",
            items = listOf(
                GuideItem(
                    title = "盲打替代翻日历",
                    tag = "核心逻辑",
                    content = "在 2020 年代，年份前缀 20..29 与月份 01..12 完全互斥，系统自适应判定。\n系统彻底抛弃繁琐低效的系统日历弹窗选择器，手起键落，打满即自动落盘，将单品效期录入压缩至 1~2 秒/件。"
                ),
                GuideItem(
                    title = "看图认货替代核对条码",
                    tag = "视觉优势",
                    content = "人眼识别商品外包装图样比低头核对 13 位 69 条形码快 10 倍以上。\n无论是新员工巡架找货，还是早班临期排查，凭借包装图样直接伸手定位货品，效率倍增。"
                ),
                GuideItem(
                    title = "100% 离线优先架构",
                    tag = "数据安全",
                    content = "所有商品与在架批次优先 0 毫秒写入本地 SQLite (Room) 单一真实数据源。\n无网、断网、弱网丝毫不影响理货速度。联网时由后台静默同步至 Supabase 云端。"
                )
            )
        ),
        GuideSection(
            id = "scanner",
            title = "极速理货主屏 SOP",
            emoji = "⚡",
            subtitle = "扫码 ➔ 识别 ➔ 盲打/OCR ➔ 自动落盘标准操作流程",
            items = listOf(
                GuideItem(
                    title = "1. 扫码识别 (0 点击)",
                    tag = "基础操作",
                    content = "打开应用默认进入“极速理货”界面。镜头对准商品 13 位条形码（69 码），系统毫秒级对焦并蜂鸣提示：",
                    steps = listOf(
                        "已收录商品：界面瞬间展示商品名、规格、货架分区及当前在架批次。",
                        "新商品：若云端未收录，弹出单指快捷预设药丸（7天 / 30天 / 6个月 / 仅到期日），一键完成建档，不阻断理货。"
                    ),
                    tips = listOf(
                        "遇到细小条码无需凑近，轻点左上角 [1.5x] / [2.0x] 药丸或双指捏合缩放；",
                        "遇到背光或货架阴暗处，轻点右上角手电筒图标开启常亮补光；",
                        "点击画面任意位置可发起手动测光对焦。"
                    )
                ),
                GuideItem(
                    title = "2. 录入效期 (推荐 3 种姿势)",
                    tag = "录入技巧",
                    content = "系统键盘数字大、间距宽，大拇指单手盲打即可：",
                    steps = listOf(
                        "姿势 A【键盘盲打·最高频】：今年商品直接盲打 4 位月日（如 5月18日打 0518），系统结合今年秒级推导到期日；去年商品可直接打 6 位（如 251015）或点 [2025年(去)] 药丸；鲜奶面包直接点 [今日生产]；整箱连扫点 [同上一批]。",
                        "姿势 B【AI 视觉自动识日期】：扫码后系统自动切换至中央黄色视口日期 OCR 模式。将喷码置于视口内，中文工业语义模型单帧高置信度即刻自动确认入库。",
                        "姿势 C【仅录到期日（进口/烘焙）】：点击键盘右上角 [切换:到期日] 药丸，直接输入包装上标明的 EXP 到期日。"
                    )
                ),
                GuideItem(
                    title = "3. 商品实物拍照与高清放大",
                    tag = "看图找货",
                    content = "为商品建立直观的实物照片档案，方便后续巡架核对：",
                    steps = listOf(
                        "扫码自动抓拍：扫描条形码成功瞬间，系统默认自动抓拍当前镜头画面作为商品实物图，建档与初次归档零额外操作。",
                        "手动随时重拍：如需拍摄商品正面或重新构图，轻触商品卡片缩略图或在全屏预览中点击 [重新拍摄]，即可现场重拍覆盖。",
                        "拍完驻留预览：手动拍照完成后界面自动停留在高清大图页，可放大检查是否清晰，满意点 [完成]，不满意点 [重新拍摄]。",
                        "放大查看大图：在极速理货、临期看板或商品字典中，轻触缩略图均可全屏放大查看包装细节。"
                    )
                ),
                GuideItem(
                    title = "4. 容错与防呆机制",
                    tag = "安全保障",
                    content = "理货过程中的撤回、修改与警报支持：",
                    steps = listOf(
                        "误扫了商品：点击商品卡片右上角红色的 [重选] 按钮，立即放弃并重置镜头，不用退出应用。",
                        "品名不准确：点击商品名称旁边的 ✎ 编辑图标，即刻弹出修改品名弹窗，输入正确名称点击保存永久生效。",
                        "打错了日期：提交后屏幕底部弹出 4 秒防误操作悬浮条，点击 [撤销] 即可秒级回退上一批次。",
                        "严重过期拦截：若录入的日期经推导已是过期商品，系统会触发急促蜂鸣警报 + 强震动 + 红色弹窗拦截，并语音播报“警报，已过期”，防止过期食品误混入货架。"
                    )
                )
            )
        ),
        GuideSection(
            id = "dashboard",
            title = "临期预警看板巡检",
            emoji = "🛡️",
            subtitle = "早晚巡店巡检标准闭环流程",
            items = listOf(
                GuideItem(
                    title = "三级预警智能分级",
                    tag = "巡检标准",
                    content = "看板将门店所有批次自动归类为三个处置梯队：",
                    steps = listOf(
                        "🔴 立即下架 (已超期)：每日晨检必须清零，一键下架/报损出库。",
                        "🟠 临期预警 (重点关注)：已进入紧急预警期，巡查货架，拉至排头或暂停进货。",
                        "🟡 促销打折 (临界批次)：达到临界打折天数，贴黄色打折签加速动销。"
                    )
                ),
                GuideItem(
                    title = "货架分区巡查与看图定位",
                    tag = "实战方法",
                    content = "看板自动按“货架分区”（如酒水饮料区、短保烘焙区、冷藏乳品区）吸顶分组。\n巡检员走到对应物理货架前，对照该分区列表，凭借卡片上的实物照片和“剩 X 天”标识直接伸手抽货，省时省力。"
                ),
                GuideItem(
                    title = "一键闭环处置",
                    tag = "闭环管理",
                    content = "找到货架上的实物后，点击卡片右下角对应操作：",
                    steps = listOf(
                        "[下架]：商品已撤出货架，批次自动标记为 REMOVED，不再在看板提醒。",
                        "[售罄]：顾客已买走，标记为 SOLD_OUT。",
                        "[折价]：已贴临期打折签，进入打折追踪状态。"
                    )
                )
            )
        ),
        GuideSection(
            id = "catalog",
            title = "商品字典与批量管理",
            emoji = "📦",
            subtitle = "商品档案维护、批量删除与保质期管理",
            items = listOf(
                GuideItem(
                    title = "海量开源种子库与 POS 导入",
                    tag = "基础建档",
                    content = "系统已集成全国超市近百万条正品 69 码商品库，扫码即可自动匹配品名、规格与默认保质期。\n支持点击顶部 [导入CSV]，选择门店收银系统的商品导出表格，批量覆盖为门店专属品名与预警期。"
                ),
                GuideItem(
                    title = "编辑保质期不丢图",
                    tag = "无损修改",
                    content = "点击商品卡片右侧的保质期药丸可随时调整天数/月数/单位，系统底层自动继承商品实物照片，绝不因修改保质期导致图片丢失。"
                ),
                GuideItem(
                    title = "单件与批量勾选删除",
                    tag = "批量操作",
                    content = "支持灵活淘汰与清理过期商品：",
                    steps = listOf(
                        "单件删除：点击商品进入编辑弹窗，左下角提供红色的 [删除商品] 按钮，确认后同步清理其在架批次。",
                        "批量管理：点击顶部 [批量] 按钮切入多选模式，勾选多个商品或点 [全选]，点击红色 [删除(X)] 按钮即可一键批量清空。"
                    )
                )
            )
        ),
        GuideSection(
            id = "backup",
            title = "数据备份与跨机迁移",
            emoji = "🔄",
            subtitle = "全量数据与高清实物图片无损打包迁移",
            items = listOf(
                GuideItem(
                    title = "导出完整备份包 (.zip)",
                    tag = "数据导出",
                    content = "在“同步与备份”页面，点击 [导出备份 (.zip)]：",
                    steps = listOf(
                        "系统将所有商品档案、在架批次数据（data.json）及所有已拍摄高清实物图片（images/*.webp）打包进一个 zip 文件。",
                        "可将 zip 保存至系统相册/文件夹、发送至微信文件传输助手或存入网盘。"
                    )
                ),
                GuideItem(
                    title = "新机一键恢复",
                    tag = "换机迁移",
                    content = "更换手机或安装新设备后：",
                    steps = listOf(
                        "将备份的 .zip 文件下载到新手机中。",
                        "在鲜盾“同步与备份”页面点击 [从备份包恢复] 并选择该 zip。",
                        "系统数秒内自动解压图片并恢复全量商品与批次记录，新手机无缝接管门店数据。"
                    )
                )
            )
        ),
        GuideSection(
            id = "update",
            title = "应用更新与版本发布",
            emoji = "🚀",
            subtitle = "基于 Supabase 云分发的无感自动检测与静默升级",
            items = listOf(
                GuideItem(
                    title = "启动自动检测新版本",
                    tag = "自动升级",
                    content = "鲜盾采用双模在线检测通道：",
                    steps = listOf(
                        "开机自检：每次打开 App，系统在后台静默发起版本检测，有新版本时优雅弹出更新卡片与升级日志说明。",
                        "Supabase 高速云分发：完美适配 GitHub 私有仓库，国内网络免挂代理，秒速下载最新 APK 安装包。",
                        "已有数据安全保障：下载后一键呼起 Android 原生安装器覆盖安装，门店现有所有商品档案、批次与拍照 100% 完整保留。"
                    ),
                    tips = listOf(
                        "在“系统与备份”页面可随时点击 [检查新版本] 手动拉取最新版本。"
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
