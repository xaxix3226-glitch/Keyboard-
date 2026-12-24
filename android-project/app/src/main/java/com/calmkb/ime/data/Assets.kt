package com.calmkb.ime.data

import android.content.Context

/** Offline word meanings from Open English WordNet (CC BY 4.0), loaded on first use. */
class Meanings(context: Context) {

    private val assets = context.applicationContext.assets
    private val words: HashMap<String, String> by lazy {
        val map = HashMap<String, String>(70_000)
        assets.open("meanings_en.txt").bufferedReader().useLines { lines ->
            lines.forEach { map[it.substringBefore('\t')] = it.substringAfter('\t') }
        }
        map
    }

    /** Call off the main thread. Also tries the base form of plurals and verb endings. */
    fun lookup(word: String): String? {
        val w = word.lowercase()
        val forms = mutableListOf(w)
        if (w.endsWith("'s")) forms += w.dropLast(2)
        if (w.endsWith("ies")) forms += w.dropLast(3) + "y"
        if (w.endsWith("es")) forms += w.dropLast(2)
        if (w.endsWith("s")) forms += w.dropLast(1)
        for (ending in listOf("ing", "ed")) {
            if (w.endsWith(ending) && w.length > ending.length + 2) {
                val stem = w.dropLast(ending.length)
                forms += listOf(stem, stem + "e", stem.dropLast(1))
            }
        }
        for (form in forms) words[form]?.let { return if (form == w) it else "($form) $it" }
        return null
    }
}

/** Common English word pairs, used until the keyboard has learned the user's own. */
object StarterPairs {
    private val pairs: Map<String, List<String>> = """
        i:am,have,will|you:are,can,have|he:is,was,has|she:is,was,has|we:are,will,can|they:are,will,have
        it:is,was,will|the:same,first,best|a:lot,good,few|an:hour,old,email|to:be,the,get|of:the,a,my
        in:the,a,my|on:the,my,a|at:the,home,school|for:the,a,me|with:the,me,you|and:the,i,then
        is:the,a,not|are:you,the,not|was:the,a,not|am:going,not,so|will:be,you,not|can:you,i,be
        have:a,to,been|has:been,a,to|had:a,to,been|do:you,not,it|does:not,it,he|did:you,not,it
        don't:know,have,worry|can't:wait,be,believe|my:friend,name,phone|your:phone,name,own
        his:own,name,phone|her:own,name,phone|our:own,house,team|their:own,house,way|this:is,week,one
        that:is,i,you|what:is,are,do|how:are,is,do|why:are,is,do|where:are,is,do|when:are,is,you
        who:is,are,was|good:morning,night,luck|thank:you,god|thanks:for,a,so|please:let,send,call
        let:me,us,him|see:you,the,if|going:to,home,on|want:to,a,the|need:to,a,the|would:be,like,you
        could:be,you,not|should:be,have,i|happy:birthday,new,to|be:a,the,able|not:sure,be,a
        so:much,that,i|very:much,good,well|just:a,got,want|know:what,that,if|think:i,it,that
        like:to,a,the|me:know,to,and|how's:it,the,your|i'm:not,going,so|it's:a,not,the|hi:there,how
        hello:how,there|no:one,problem,i|yes:i,please|if:you,i,it|but:i,the,it|or:not,the,a
    """.trimIndent().split('|', '\n').filter { ':' in it }.associate { entry ->
        entry.substringBefore(':').trim() to entry.substringAfter(':').split(',')
    }

    fun after(word: String): List<String> = pairs[word.lowercase()].orEmpty()
}
