package app.rvc.core

data class ReleaseNote(val text: String, val marker: String? = null, val heading: Boolean = false)

enum class ReleaseNoteStyle { PLAIN, STRONG, EMPHASIS, CODE }

data class ReleaseNoteSpan(val text: String, val style: ReleaseNoteStyle = ReleaseNoteStyle.PLAIN)

private val headingPrefix = Regex("""^#{1,6}\s+""")
private val bulletPrefix = Regex("""^(?:[-*+•]|\d{1,3}[.)])\s+""")
private val inlineMarkup = Regex("""\[([^\]\n]+)\]\(([^)\s]+)\)|`([^`\n]+)`|\*\*([^*\n]+)\*\*|__([^_\n]+)__|(?<!\w)\*([^*\n]+)\*(?!\w)|(?<!\w)_([^_\n]+)_(?!\w)""")

fun releaseNotes(notes: List<String>): List<ReleaseNote> = buildList {
    for (note in notes) {
        var current: ReleaseNote? = null
        for (line in note.lineSequence().map(String::trim)) {
            val heading = headingPrefix.find(line)
            val bullet = bulletPrefix.find(line)
            when {
                line.isEmpty() || heading != null || bullet != null -> {
                    current?.let(::add)
                    current = when {
                        heading != null -> ReleaseNote(line.substring(heading.value.length), heading = true)
                        bullet != null -> {
                            val marker = bullet.value.trim()
                            ReleaseNote(line.substring(bullet.value.length), marker.takeIf { it.first().isDigit() } ?: "•")
                        }
                        else -> null
                    }
                }
                current?.heading == true -> {
                    add(current)
                    current = ReleaseNote(line)
                }
                current == null -> current = ReleaseNote(line, "•")
                else -> current = current.copy(text = current.text + "\n" + line)
            }
        }
        current?.let(::add)
    }
}

fun releaseNoteSpans(text: String): List<ReleaseNoteSpan> = buildList {
    var start = 0
    for (match in inlineMarkup.findAll(text)) {
        if (match.range.first > start) add(ReleaseNoteSpan(text.substring(start, match.range.first)))
        val (linkText, _, code, bold, alternateBold, italic, alternateItalic) = match.destructured
        add(when {
            linkText.isNotEmpty() -> ReleaseNoteSpan(linkText, ReleaseNoteStyle.PLAIN)
            code.isNotEmpty() -> ReleaseNoteSpan(code, ReleaseNoteStyle.CODE)
            bold.isNotEmpty() || alternateBold.isNotEmpty() -> ReleaseNoteSpan(bold.ifEmpty { alternateBold }, ReleaseNoteStyle.STRONG)
            else -> ReleaseNoteSpan(italic.ifEmpty { alternateItalic }, ReleaseNoteStyle.EMPHASIS)
        })
        start = match.range.last + 1
    }
    if (start < text.length) add(ReleaseNoteSpan(text.substring(start)))
}
