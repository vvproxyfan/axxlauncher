package app.olauncher.data

data class FolderApp(
    val label: String,
    val packageName: String,
    val activityClassName: String?,
    val user: String,
    val isShortcut: Boolean = false,
    val shortcutId: String = "",
) {
    val identity: String
        get() = if (isShortcut) {
            "s:$packageName|$shortcutId|$user"
        } else {
            "a:$packageName|$user"
        }
}

data class HomeFolder(
    val name: String,
    val apps: List<FolderApp>,
)
