package com.lechixy.lyri.data.romanize

/** Cyrillic as English speakers write its sounds. ICU's own transform needs accents that a reader would have to know. */
internal object Cyrillic {
    private val letters: Map<Char, String> =
        ("а a,б b,в v,г g,д d,е e,ё yo,ж zh,з z,и i,й y,к k,л l,м m,н n,о o,п p,р r,с s,т t,у u,ф f,х kh,ц ts,ч ch,ш sh,щ shch,ъ ,ы y,ь ,э e,ю yu,я ya," +
            "і i,ї yi,є ye,ґ g,ў w,ј j,љ lj,њ nj,ћ c,ђ dj,џ dz,ѓ gj,ќ kj,ѕ dz,ә a,ө o,ү u,ұ u,қ q,ғ gh,ң ng,һ h")
            .split(',').associate { it[0] to it.substring(2) }

    fun latin(text: String): String = buildString {
        text.forEachIndexed { index, letter ->
            val sound = letters[letter.lowercaseChar()]
            when {
                sound == null -> append(letter)
                !letter.isUpperCase() -> append(sound)
                // A capital opens a word, or stands among other capitals.
                text.getOrNull(index + 1)?.isUpperCase() == true || (index > 0 && text[index - 1].isUpperCase()) -> append(sound.uppercase())
                else -> append(sound.replaceFirstChar(Char::uppercaseChar))
            }
        }
    }
}
