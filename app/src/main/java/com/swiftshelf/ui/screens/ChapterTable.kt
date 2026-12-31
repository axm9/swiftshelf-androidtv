package com.swiftshelf.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swiftshelf.data.model.Chapter

// Title / Start / Duration columns shared by the player's chapter list and the book details page.
private val TimeColumnWidth = 88.dp

/** Column labels. [titleInset] lines "Title" up with the chapter titles, past the row numbers. */
@Composable
internal fun ChapterTableHeader(horizontalPadding: Dp, titleInset: Dp, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelLarge
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 6.dp)) {
        Text("Title", style = style, color = color, modifier = Modifier.weight(1f).padding(start = titleInset))
        TimeCell("Start", style, color)
        TimeCell("Duration", style, color)
    }
}

/** The Start and Duration cells of one chapter row. */
@Composable
internal fun RowScope.ChapterTimeCells(chapter: Chapter, color: Color) {
    val style = MaterialTheme.typography.bodyMedium
    val start = chapter.start ?: 0.0
    TimeCell(formatTimeSeconds(start), style, color)
    TimeCell(chapter.end?.let { formatTimeSeconds(it - start) } ?: "–", style, color)
}

@Composable
private fun TimeCell(text: String, style: TextStyle, color: Color) {
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(TimeColumnWidth)
    )
}
