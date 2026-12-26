package us.leaf3stones.hy2desk

/** Best-effort cleanup or notification: run [block] and swallow any exception. */
fun quiet(block: () -> Unit) {
    try {
        block()
    } catch (_: Exception) {
    }
}
