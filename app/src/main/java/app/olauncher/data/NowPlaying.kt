package app.olauncher.data

object NowPlaying {

    @Volatile
    var title: String? = null
        private set

    @Volatile
    var artist: String? = null
        private set

    @Volatile
    var isPlaying: Boolean = false
        private set

    fun update(title: String?, artist: String?, isPlaying: Boolean) {
        this.title = title?.trim()?.takeIf { it.isNotEmpty() }
        this.artist = artist?.trim()?.takeIf { it.isNotEmpty() }
        this.isPlaying = isPlaying
    }

    fun clear() {
        title = null
        artist = null
        isPlaying = false
    }
}
