package com.galstruo.app.engine

import android.content.res.AssetManager
import java.io.InputStream
import java.text.Normalizer

/** 日中短句翻译。无服务配置、网络或持久化写入。只替换完整匹配的分句。 */
internal class OfflineJapanese(open: (String) -> InputStream) {
    companion object {
        @Volatile private var instance: OfflineJapanese? = null
        fun get(assets: AssetManager): OfflineJapanese = instance ?: synchronized(this) {
            instance ?: OfflineJapanese { assets.open("ja/$it") }.also { instance = it }
        }
    }

    private val phrases = HashMap<String,String>()
    private val words = HashMap<String,String>()
    private val common = HashSet<String>()
    private val actions = HashMap<String,String>()
    private val separators = Regex("""[^\s、。！？!?，,.…「」『』（）()：:;；〜～♪♡]+""")
    private val polite = Regex("""(?:さん|ちゃん|くん|君|様|先輩)$""")
    private val numbers = Regex("""([0-9]+)(時|分|人|日|年|月|回|歳|円|個)""")
    private val endings = listOf("んですか","でしょうか","ですか","ましたか","ますか","なのか","のか","だよね",
        "だよ","だね","だな","だぞ","だろう","だろ","よね","かな","かい","わね","わよ","ですね","ですよ","です","だ","ね","よ","な","ぞ","か","の")
    private val particles = listOf("から","まで","は","が","を","に","で","へ","と","も")

    init {
        open("pairs.tsv").bufferedReader().forEachLine { row ->
            // 后四列记录原句与译文的编号和作者，不加载到常驻词库。
            val split = row.indexOf('\t')
            phrases[row.substring(0,split)] = row.substring(split+1, row.indexOf('\t',split+1))
        }
        open("words.tsv").bufferedReader().forEachLine { row ->
            words[row.substringBefore('\t')] = row.substringAfter('\t')
        }
        open("game.tsv").bufferedReader().forEachLine { row ->
            val (type, keys, value) = row.split('\t')
            for (key in keys.split('/')) when (type) {
                "P" -> phrases[key] = value
                "N" -> { words[key] = value; common += key }
                else -> forms(key, value, type == "I")
            }
        }
    }

    // 生成常见一段、五段及不规则活用。@ 是中文宾语的位置。
    private fun forms(key: String, value: String, ichidan: Boolean) {
        val base = key.dropLast(1)
        val (stem, negative, te, past, invitation) = when {
            key.endsWith("する") -> key.dropLast(2).let { listOf(it+"し",it+"し",it+"して",it+"した",it+"しよう") }
            key == "来る" -> listOf("来","来","来て","来た","来よう")
            key.endsWith("くる") -> key.dropLast(2).let { listOf(it+"き",it+"こ",it+"きて",it+"きた",it+"こよう") }
            ichidan -> listOf(base,base,base+"て",base+"た",base+"よう")
            else -> {
                val i = "うくぐすつぬぶむる".indexOf(key.last())
                if (i < 0) return
                val form = when {
                    key == "行く" || key == "いく" -> "って"
                    else -> listOf("って","いて","いで","して","って","んで","んで","んで","って")[i]
                }
                listOf(base+"いきぎしちにびみり"[i],base+"わかがさたなばまら"[i],base+form,
                    base+form.dropLast(1)+(if (form.last()=='て') "た" else "だ"),base+"おこごそとのぼもろ"[i]+"う")
            }
        }
        fun put(zh: String, vararg jp: String) { jp.forEach { actions[it] = zh } }
        put("$value@",key,stem+"ます")
        put("${value}了@",past,stem+"ました")
        put("不$value@",negative+"ない",stem+"ません")
        put("没$value@",negative+"なかった",stem+"ませんでした")
        put("想$value@",stem+"たい",stem+"たいです")
        put("想$value@了",stem+"たかった")
        put("不想$value@",stem+"たくない",stem+"たくありません")
        put("$value@吧",invitation,stem+"ましょう")
        put("要不要$value@",stem+"ませんか")
        put("$value@",te)
        put("请$value@",te+"ください",te+"くれ")
        put("别$value@",negative+"ないで",negative+"ないでください")
        val ongoing = if (key in listOf("知る","愛する","住む","持つ","思う","覚える")) "" else "正在"
        put("$ongoing$value@",te+"いる",te+"います",te+"る")
        put("$ongoing$value@",te+"いた",te+"いました")
        put("没在$value@",te+"いない",te+"ない")
        put("可以$value@",te+"もいい")
    }

    private fun Map<String,String>.noun(s: String, depth: Int = 0): String? {
        if (s.isEmpty() || s.length > 48 || depth > 4) return null
        get(s)?.let { return it }
        words[s]?.let { return it }
        if (s.length > 2 && s.take(2) in listOf("この","その","あの")) {
            return (if (s.startsWith("この")) "这" else "那") + (noun(s.drop(2), depth+1) ?: return null)
        }
        if (s.startsWith("いい") && s.length > 2) return "好"+(noun(s.drop(2),depth+1) ?: return null)
        if ('の' in s) {
            val x = noun(s.substringBefore('の'),depth+1) ?: return null
            val y = s.substringAfter('の')
            return if (y == "こと" || y == "事") {
                if (x in listOf("今天","昨天","明天","那天","那时","以前")) x+"的事" else x
            } else x+"的"+(noun(y,depth+1) ?: return null)
        }
        val suffix = polite.find(s)?.value
        if (suffix != null && s.length > suffix.length) {
            val who = s.dropLast(suffix.length)
            if (who.length <= 6 && who.all { it in '一'..'鿿' || it in 'ァ'..'ヶ' || it in 'ぁ'..'ゖ' }) {
                return (get(who) ?: words[who] ?: who) + when (suffix) {
                    "ちゃん" -> "酱"
                    "様" -> "大人"
                    "先輩" -> "前辈"
                    "くん","君" -> "君"
                    else -> "同学"
                }
            }
        }
        numbers.matchEntire(s)?.let { return it.groupValues[1]+when (s.last()) {
            '時' -> "点"; '歳' -> "岁"; '円' -> "日元"; '個' -> "个"; '回' -> "次"; else -> s.last().toString()
        } }
        return null
    }

    private val pre = "明日の朝 放課後 今朝 今日 今晩 明日 昨日 今夜 昨夜 毎朝 毎日 週末 さっき 来週 今年 今 一緒に いっしょに ずっと もっと もう少し 少し ちょっと もう一度 まだ また もう 早く すぐに すぐ いつも よく やっと きっと 絶対に 絶対 たぶん 多分 本当に ほんとに とても すごく ちゃんと 一人で こっそり ゆっくり 突然".split(' ')

    private fun Map<String,String>.render(prefix: String, verb: String): String? {
        val before = StringBuilder()
        val modifiers = StringBuilder()
        var obj = ""
        var rest = prefix
        val motion = verb.contains('去') || verb.contains('回') || verb.contains('来') || verb.contains('进')
        while (rest.isNotEmpty()) {
            val adv = pre.firstOrNull { rest.startsWith(it) }
            if (adv != null && rest.getOrNull(adv.length) !in listOf('の','は','も','が','を')) {
                val dest = if (adv in listOf("一緒に","いっしょに","一人で","もう一度","また","もっと","ゆっくり")) modifiers else before
                dest.append(words.getValue(adv))
                rest = rest.drop(adv.length)
                continue
            }
            var found = false
            for (i in 1 until minOf(rest.length,49)) {
                val part = particles.firstOrNull { rest.startsWith(it,i) } ?: continue
                val n = noun(rest.substring(0,i)) ?: continue
                when (part) {
                    "を","へ" -> { if (obj.isNotEmpty()) return null; obj = n }
                    "に" -> if (motion || verb.contains('见')) {
                        if (obj.isNotEmpty()) return null
                        obj = n
                    } else modifiers.append(if (verb.contains("说") || verb.contains("告诉")) "对" else "在").append(n)
                    "で" -> modifiers.append(if (n in listOf("电车","公交车","自行车")) "乘" else "在").append(n)
                    "と" -> modifiers.append("和").append(n)
                    "から" -> before.append("从").append(n)
                    "まで" -> before.append("到").append(n)
                    "も" -> before.append(n).append("也")
                    "が" -> if (verb.contains("喜欢") || verb.contains("讨厌")) obj = n else before.append(n)
                    else -> before.append(n)
                }
                rest = rest.drop(i+part.length)
                found = true
                break
            }
            if (!found) return null
        }
        val action = if (obj.isEmpty() && verb.contains("回@")) verb.replace("回@", "回去@") else verb
        val modal = listOf("不想","要不要","正在","想","可以","请","别").firstOrNull { action.startsWith(it) }.orEmpty()
        val v = action.drop(modal.length).replace("@",obj)
        val lead = if (modal == "正在" && modifiers.startsWith("在")) "正" else modal
        return before.toString()+lead+modifiers+v
    }

    private fun Map<String,String>.predicate(s: String): String? {
        for (i in maxOf(0,s.length-16) until s.length) {
            val v = actions[s.substring(i)] ?: continue
            render(s.substring(0,i),v)?.let { return it }
        }
        return null
    }

    private fun Map<String,String>.clause(s: String, question: Boolean): String? {
        if (s.length > 160) return null
        get(s)?.let { return it }
        if (question && s == "大丈夫") return "没事吧"
        val custom = keys.any { s.contains(it) }
        if (!custom) phrases[s]?.let { return it }
        if (s.none { it in 'ぁ'..'ヿ' }) return if (s in common) words[s] else null
        predicate(s)?.let { return it }
        val ending = endings.firstOrNull { s.length > it.length && s.endsWith(it) }.orEmpty()
        val body = when (ending) {
            "ますか","ましたか" -> s.dropLast(1)
            else -> s.dropLast(ending.length)
        }
        val tail = if (!question && ending.endsWith("か") && !body.startsWith("何") && !body.startsWith("どう")) "吗" else ""
        if (!custom) phrases[body]?.let { return it+tail }
        predicate(body)?.let { return it+tail }
        if (body.startsWith("私の名前は") && body.length > 5) return "我叫"+(get(body.drop(5)) ?: body.drop(5))
        if (body.endsWith("はいい天気")) return (noun(body.dropLast(5)) ?: return null)+"天气很好"+tail
        val adj = listOf("大好き","好きじゃない","好き","嫌い","大丈夫","元気","綺麗","きれい","可愛い","かわいい","美味しい","おいしい","嬉しい","楽しい","面白い","寂しい","悲しい","怖い","寒い","暑い","眠い","優しい","いい")
        for (word in adj) if (body.endsWith(word)) {
            val v = if (word == "好きじゃない") "不喜欢" else if (word == "元気") "精神很好" else words[word] ?: continue
            val left = body.dropLast(word.length)
            render(left,"$v@")?.let { return it+tail }
            if ("喜欢" in v || v == "讨厌") noun(left)?.let { return v+it+tail }
        }
        if (ending.isNotEmpty() && 'は' in body) {
            val subject = noun(body.substringBefore('は')) ?: return null
            val description = noun(body.substringAfter('は')) ?: return null
            return subject+"是"+description+tail
        }
        return noun(s) ?: noun(body)?.plus(tail)
    }

    fun translate(text: String, glossary: Map<String,String> = emptyMap()): String {
        if (text.length > 3000 || text.any { it in "\\<>&" || it.isISOControl() && it !in "\r\n\t" }) return text
        val output = separators.replace(text) { token ->
            val s = Normalizer.normalize(token.value,Normalizer.Form.NFKC)
            val question = text.getOrNull(token.range.last+1) in listOf('？','?')
            glossary.clause(s,question) ?: token.value
        }
        return if (output == text) text else output.replace('、','，')
    }
}
