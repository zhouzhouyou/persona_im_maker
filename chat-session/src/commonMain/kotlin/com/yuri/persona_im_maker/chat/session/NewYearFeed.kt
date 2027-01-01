package com.yuri.persona_im_maker.chat.session

import com.yuri.im.schema.*
import com.yuri.im.schema.StandardMessageSender.*

internal fun newYearFeed(): Feed {
    fun invitation(sender: StandardMessageSender, summary: String, text: String, vararg options: String): FeedItem {
        val messages = listOf(ReceiveMessage(sender, content = text), ReplyOptions(options.toList()))
        val chat = ChatSession("nye-" + sender.name.removePrefix("SENDER_"), "", messages, BackgroundParticle.SNOWFLAKE)
        return FeedItem(chat, sender, summary, 12, 31, Weekday.Sa)
    }

    val items = listOf(
        invitation(SENDER_RYUJI, "跨年拉面！",
            "喂，今晚去吃拉面吧！十一点五十九分开始吸，咱们一口气把面吸到明年！",
            "你先别呛着", "老地方见？", "我能带几个人？"),
        invitation(SENDER_ANN, "蛋糕的热量会留在去年哦",
            "听说跨年吃的蛋糕，热量会留在去年哦！今晚要不要一起验证一下？",
            "谁告诉你的？", "我负责吃另一半", "等我查一下"),
        invitation(SENDER_YUSUKE, "想借你当一晚的模特",
            "今晚能来海边当我的模特吗？我想画一个人在等新年的样子，来回车费也拜托你了。",
            "你连回程都没留？", "我可以等到日出", "能画我在打工吗？"),
        invitation(SENDER_FUTABA, "双人限定，禁止组队！",
            "今晚开启双人跨年副本！禁止掉线，禁止挂机，尤其禁止和别人组队！",
            "收到，导航员", "能中途存档吗？", "已经有人邀我了"),
        invitation(SENDER_YUUKI, "倒计时已经做好了",
            "怪盗频道的倒计时做好了……那个，今晚能不能来我家，陪我一起数最后十秒？",
            "十秒就够了吗？", "我带点喝的去", "我看看时间"),
        invitation(SENDER_SHINYA, "今晚可以玩到十二点！",
            "哥哥，今晚来我家对战吧！妈妈说今天可以玩到十二点，最后一局我可不会让你哦！",
            "那就赌上称号吧", "我也不会放水", "能先预约明年的首战吗？"),
        invitation(SENDER_MAKOTO, "今晚一起去神社跨年吧？",
            "今晚一起去神社跨年吧？我查过了，过了零点还有电车……所以，我们可以多待一会儿。",
            "我也想和你多待一会儿", "连回程都安排好了？", "几点在哪儿见？"),
        invitation(SENDER_HARU, "只有我们两个人哦",
            "今晚陪我看烟花好吗？我把顶楼的餐厅包下来了，这样就只有我们两个人了呢。",
            "整层？", "我来煮咖啡", "现在取消还来得及吗？"),
        invitation(SENDER_KASUMI, "学长，今晚能见面吗？",
            "学长！今年最后一个见到的人，和明年第一个见到的人，我都想是你！",
            "我也是", "今晚几点？", "让我考虑一下"),
        invitation(SENDER_HIFUMI, "今年的最后一局",
            "今晚来教堂下今年的最后一局吧，倘若你输了，明年的第一天也得陪我。",
            "那我赢了呢？", "看来只能认输了", "容我长考"),
        invitation(SENDER_TAE, "来测一下心跳？",
            "小白鼠，今晚来诊所陪我跨年吧，我想测测零点时凑近你耳边说话，你的心跳会有多快。",
            "现在就已经很快了", "会说什么？", "能先量个血压吗？"),
        invitation(SENDER_SADAYO, "今晚不接单了",
            "今晚不接单了……不过，你要是愿意陪老师窝在被炉里看红白，倒是可以去你那儿。",
            "我去买橘子", "会睡着的吧？", "我先收拾一下"),
        invitation(SENDER_ICHIKO, "大怪盗的年末独家专访",
            "今晚来十字路口陪我倒数吧，顺便独家采访一下，大怪盗今年到底偷了多少少女的心？",
            "无可奉告", "能匿名吗？", "我也正在数"),
        invitation(SENDER_CHIHAYA, "怎么每次都不一样？",
            "今晚能来陪我一起跨年吗？好奇怪，明明占卜了这么多次，您今晚的约会对象怎么每次都不一样？",
            "能帮我选一个吗？", "能让我分身吗？", "能把今晚变成八晚吗？"),
    )
    return Feed("今晚，你打算和谁一起跨年？", items, BackgroundParticle.SNOWFLAKE,
        steps = items.map { PlaybackStep(it.session.sessionID, end = 1, hold = true) })
}
