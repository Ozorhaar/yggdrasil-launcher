package com.ozorhaar.gullinkambi

/** The alarm sounds, all from Yggdrasil's own set and inside the app, so they play before the phone is first unlocked. */
object Sounds {
    class Sound(val key: String, val name: String, val res: Int)
    const val DEFAULT = "longship"
    val ALL by lazy {
        listOf(
            Sound("longship", "Longship", R.raw.longship),
            Sound("heimdall", "Heimdall's horn", R.raw.heimdall),
            Sound("allfather", "Allfather", R.raw.allfather),
            Sound("mountain_king", "Mountain King", R.raw.mountain_king),
            Sound("lyre", "Freyja's lyre", R.raw.lyre),
        )
    }
    fun of(key: String) = ALL.firstOrNull { it.key == key } ?: ALL.first()
}
