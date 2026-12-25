package com.alex.storyshelf.tests
import com.alex.storyshelf.domain.ChunkPlanner
import java.io.File

object ExportPage {
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 2)
        val text = File(args[0]).readText().trim()
        val parts = ChunkPlanner.plan(text).toList()
        check(parts.joinToString("") { it.text }.filterNot(Char::isWhitespace) == text.filterNot(Char::isWhitespace))
        File(args[1]).writeText(parts.joinToString("\n") { it.text } + "\n")
        println("Exported ${parts.size} passages with exact non-whitespace coverage")
    }
}
