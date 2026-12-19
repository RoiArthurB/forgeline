package fr.arthurbrugiere.forgeline.core.markdown

import android.os.Trace

internal object TraceSections {
    const val HIGHLIGHT_FILE = "Forgeline.highlightFile"
    const val HIGHLIGHT_FENCE = "Forgeline.highlightFence"
    const val TOKENIZE = "Forgeline.tokenize"
    const val SPLIT_LINES = "Forgeline.splitLines"
    const val README_PREPARE = "Forgeline.readmePrepare"
    const val MARKDOWN_PARSE = "Forgeline.markdownParse"
}

internal inline fun <T> traced(section: String, block: () -> T): T {
    Trace.beginSection(section)
    try {
        return block()
    } finally {
        Trace.endSection()
    }
}
