package com.swiftshelf.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swiftshelf.data.model.EpubTheme
import com.swiftshelf.data.model.LibraryFile
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.epub.EPUBParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EpubReaderScreen(
    item: LibraryItem,
    ebookFile: LibraryFile,
    initialSpreadIndex: Int = 0,
    theme: EpubTheme = EpubTheme.OLED_DARK,
    fontSizeSp: Int = 18,
    downloadEbook: suspend (itemId: String, ebookIno: String) -> Result<ByteArray>,
    onSpreadChanged: (Int) -> Unit = {},
    onThemeChange: (EpubTheme) -> Unit = {},
    onFontSizeChange: (Int) -> Unit = {},
    onDismiss: () -> Unit
) {
    val bgColor = when (theme) {
        EpubTheme.OLED_DARK -> Color.Black
        EpubTheme.SEPIA -> Color(0xFFF2E8D2)
        EpubTheme.LIGHT -> Color(0xFFFAFAFA)
    }
    val textColor = when (theme) {
        EpubTheme.OLED_DARK -> Color(0xFFDCDCDC)
        EpubTheme.SEPIA -> Color(0xFF45382C)
        EpubTheme.LIGHT -> Color(0xFF1F1F1F)
    }

    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var parsedContent by remember { mutableStateOf<EPUBParser.EPUBContent?>(null) }
    var paginatedPages by remember { mutableStateOf<List<String>>(emptyList()) }
    var spineToPageMap by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var spreadIndex by remember(item.id) { mutableIntStateOf(initialSpreadIndex.coerceAtLeast(0)) }
    var showChapterMenu by remember { mutableStateOf(false) }

    val pageAreaFocusRequester = remember { FocusRequester() }

    // Persist reading position whenever spread changes
    LaunchedEffect(spreadIndex) {
        onSpreadChanged(spreadIndex)
    }

    BackHandler(enabled = true) {
        if (showChapterMenu) showChapterMenu = false else onDismiss()
    }

    LaunchedEffect(item.id, ebookFile.ino) {
        try {
            isLoading = true
            errorMessage = null

            val ino = ebookFile.ino
            if (ino.isNullOrBlank()) {
                errorMessage = "Ebook file identifier is missing"
                isLoading = false
                return@LaunchedEffect
            }

            val downloadResult = downloadEbook(item.id, ino)
            val ebookData = downloadResult.getOrNull()
            if (ebookData == null) {
                errorMessage = downloadResult.exceptionOrNull()?.message ?: "Failed to download ebook"
                isLoading = false
                return@LaunchedEffect
            }

            val epubContent = withContext(Dispatchers.Default) { EPUBParser.parse(ebookData) }
            if (epubContent.spineItems.isEmpty()) {
                errorMessage = "This EPUB contains no readable text chapters"
                isLoading = false
                return@LaunchedEffect
            }

            parsedContent = epubContent
            isLoading = false
        } catch (e: Exception) {
            errorMessage = "Error loading ebook: ${e.message}"
            isLoading = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup()
    ) {
        // Compute responsive pagination accounting for dynamic font size
        val scaleFactor = fontSizeSp / 18f
        val panelWidthDp = ((maxWidth.value - 84f) / 2f - 60f).coerceAtLeast(240f)
        val panelHeightDp = (maxHeight.value - 150f).coerceAtLeast(240f)
        val charsPerLine = (panelWidthDp / (10.2f * scaleFactor)).toInt().coerceIn(28, 95)
        val linesPerPage = (panelHeightDp / (26f * scaleFactor)).toInt().coerceIn(8, 42)

        LaunchedEffect(parsedContent, charsPerLine, linesPerPage) {
            val content = parsedContent ?: return@LaunchedEffect
            val (pages, spineMap) = withContext(Dispatchers.Default) {
                paginateContent(content.spineItems, linesPerPage, charsPerLine)
            }
            paginatedPages = pages
            spineToPageMap = spineMap
            val maxSpread = pages.size / 2
            if (spreadIndex > maxSpread) spreadIndex = maxSpread
        }

        LaunchedEffect(isLoading, errorMessage, showChapterMenu) {
            if (!isLoading && errorMessage == null && !showChapterMenu) {
                delay(100)
                try { pageAreaFocusRequester.requestFocus() } catch (_: IllegalStateException) {}
            }
        }

        val maxSpread = paginatedPages.size / 2
        val leftPageNumber = spreadIndex * 2 - 1
        val rightPageNumber = spreadIndex * 2

        when {
            isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    CircularProgressIndicator(color = textColor)
                    Text("Loading ebook...", color = textColor, fontSize = 18.sp)
                }
            }

            errorMessage != null -> {
                val errorButtonFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    delay(100)
                    try { errorButtonFocus.requestFocus() } catch (_: IllegalStateException) {}
                }
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Error Loading Ebook", color = textColor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(errorMessage ?: "", color = textColor.copy(alpha = 0.75f), fontSize = 16.sp)
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(errorButtonFocus),
                        colors = ButtonDefaults.buttonColors(containerColor = textColor, contentColor = bgColor)
                    ) { Text("Go Back") }
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Focusable two-page spread: press D-pad Left / Right directly to flip pages!
                    var readingAreaFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 40.dp, vertical = 14.dp)
                            .focusRequester(pageAreaFocusRequester)
                            .onFocusChanged { readingAreaFocused = it.isFocused }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown) {
                                    when (event.key) {
                                        Key.DirectionLeft, Key.PageUp -> {
                                            if (spreadIndex > 0) spreadIndex -= 1
                                            true
                                        }
                                        Key.DirectionRight, Key.PageDown -> {
                                            if (spreadIndex < maxSpread) spreadIndex += 1
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                            .focusable()
                    ) {
                        PagePanel(
                            pageNumber = leftPageNumber,
                            pages = paginatedPages,
                            item = item,
                            textColor = textColor,
                            fontSizeSp = fontSizeSp,
                            modifier = Modifier.weight(1f)
                        )

                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(textColor.copy(alpha = if (readingAreaFocused) 0.35f else 0.18f))
                        )

                        PagePanel(
                            pageNumber = rightPageNumber,
                            pages = paginatedPages,
                            item = item,
                            textColor = textColor,
                            fontSizeSp = fontSizeSp,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Bottom toolbar (Chapters, Theme, A-, A+, Page indicator, Close)
                    ReaderNavigationBar(
                        canGoPrevious = spreadIndex > 0,
                        canGoNext = spreadIndex < maxSpread,
                        pageIndicator = if (paginatedPages.isNotEmpty()) {
                            "◀/▶ Page ${(rightPageNumber + 1).coerceAtMost(paginatedPages.size)} / ${paginatedPages.size}"
                        } else "",
                        theme = theme,
                        fontSizeSp = fontSizeSp,
                        textColor = textColor,
                        bgColor = bgColor,
                        onPreviousPage = { if (spreadIndex > 0) spreadIndex -= 1 },
                        onNextPage = { if (spreadIndex < maxSpread) spreadIndex += 1 },
                        onShowChapters = { showChapterMenu = true },
                        onCycleTheme = {
                            val entries = EpubTheme.entries
                            val next = entries[(entries.indexOf(theme) + 1) % entries.size]
                            onThemeChange(next)
                        },
                        onDecreaseFont = { onFontSizeChange(fontSizeSp - 2) },
                        onIncreaseFont = { onFontSizeChange(fontSizeSp + 2) },
                        onClose = onDismiss
                    )
                }

                AnimatedVisibility(visible = showChapterMenu, enter = fadeIn(), exit = fadeOut()) {
                    EpubChapterMenuOverlay(
                        tocChapters = parsedContent?.tocChapters ?: emptyList(),
                        spineToPageMap = spineToPageMap,
                        textColor = textColor,
                        bgColor = if (theme == EpubTheme.OLED_DARK) Color(0xFF141414) else bgColor,
                        onChapterSelected = { tocChapter ->
                            spineToPageMap[tocChapter.href]?.let { startPage ->
                                spreadIndex = ((startPage + 1) / 2).coerceIn(0, maxSpread)
                            }
                            showChapterMenu = false
                        },
                        onDismiss = { showChapterMenu = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun PagePanel(
    pageNumber: Int,
    pages: List<String>,
    item: LibraryItem,
    textColor: Color,
    fontSizeSp: Int,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxHeight()) {
        when {
            pageNumber < 0 -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = item.media?.metadata?.title ?: "Unknown",
                        color = textColor,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    item.media?.metadata?.getAuthorDisplayName()?.let { author ->
                        Text(text = author, color = textColor.copy(alpha = 0.75f), fontSize = 22.sp)
                    }
                }
            }

            pageNumber < pages.size -> {
                val scrollState = key(pageNumber) { rememberScrollState() }
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = pages[pageNumber],
                        color = textColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 8).sp,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 28.dp, vertical = 14.dp)
                            .verticalScroll(scrollState)
                    )
                    Text(
                        text = "${pageNumber + 1}",
                        color = textColor.copy(alpha = 0.5f),
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)
                    )
                }
            }

            else -> Spacer(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ReaderNavigationBar(
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    pageIndicator: String,
    theme: EpubTheme,
    fontSizeSp: Int,
    textColor: Color,
    bgColor: Color,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onShowChapters: () -> Unit,
    onCycleTheme: () -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ReaderIconButton(Icons.Default.ChevronLeft, "Previous", canGoPrevious, textColor, bgColor, onPreviousPage)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ReaderChip(icon = Icons.AutoMirrored.Filled.List, label = "Chapters", textColor = textColor, bgColor = bgColor, onClick = onShowChapters)
            ReaderChip(icon = Icons.Default.Palette, label = theme.displayName, textColor = textColor, bgColor = bgColor, onClick = onCycleTheme)
            ReaderChip(icon = null, label = "A−", textColor = textColor, bgColor = bgColor, onClick = onDecreaseFont)
            Text("${fontSizeSp}pt", color = textColor.copy(alpha = 0.7f), fontSize = 13.sp)
            ReaderChip(icon = null, label = "A+", textColor = textColor, bgColor = bgColor, onClick = onIncreaseFont)
            if (pageIndicator.isNotEmpty()) {
                Text(pageIndicator, color = textColor.copy(alpha = 0.65f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            ReaderChip(icon = Icons.Default.Close, label = "Close", textColor = textColor, bgColor = bgColor, onClick = onClose)
        }

        ReaderIconButton(Icons.Default.ChevronRight, "Next", canGoNext, textColor, bgColor, onNextPage)
    }
}

@Composable
private fun ReaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    textColor: Color,
    bgColor: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = if (focused) textColor else textColor.copy(alpha = if (enabled) 0.12f else 0.04f),
        border = if (focused) BorderStroke(2.dp, textColor) else null
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(icon, contentDescription, tint = if (focused) bgColor else textColor.copy(alpha = if (enabled) 0.85f else 0.25f), modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun ReaderChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    label: String,
    textColor: Color,
    bgColor: Color,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = if (focused) textColor else textColor.copy(alpha = 0.12f),
        border = if (focused) BorderStroke(2.dp, textColor) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = if (focused) bgColor else textColor, modifier = Modifier.size(16.dp))
            }
            Text(label, color = if (focused) bgColor else textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpubChapterMenuOverlay(
    tocChapters: List<EPUBParser.TOCChapter>,
    spineToPageMap: Map<String, Int>,
    textColor: Color,
    bgColor: Color,
    onChapterSelected: (EPUBParser.TOCChapter) -> Unit,
    onDismiss: () -> Unit
) {
    val firstChapterFocusRequester = remember { FocusRequester() }
    val closeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(100)
        try {
            if (tocChapters.isNotEmpty()) firstChapterFocusRequester.requestFocus()
            else closeFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.width(600.dp).heightIn(max = 580.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = bgColor)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chapters", color = textColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    var closeFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp).focusRequester(closeFocusRequester).onFocusChanged { closeFocused = it.isFocused },
                        shape = RoundedCornerShape(8.dp),
                        color = if (closeFocused) textColor else Color.Transparent
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(Icons.Default.Close, "Close", tint = if (closeFocused) bgColor else textColor)
                        }
                    }
                }
                HorizontalDivider(color = textColor.copy(alpha = 0.2f))

                if (tocChapters.isEmpty()) {
                    Text("No chapters found", color = textColor.copy(alpha = 0.55f), modifier = Modifier.padding(24.dp))
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        itemsIndexed(tocChapters) { index, chapter ->
                            var isFocused by remember { mutableStateOf(false) }
                            Surface(
                                onClick = { onChapterSelected(chapter) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (index == 0) Modifier.focusRequester(firstChapterFocusRequester) else Modifier)
                                    .onFocusChanged { isFocused = it.isFocused },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isFocused) textColor else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = chapter.title,
                                        color = if (isFocused) bgColor else textColor,
                                        fontSize = 16.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    spineToPageMap[chapter.href]?.let {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "Page ${it + 1}",
                                            color = if (isFocused) bgColor.copy(alpha = 0.75f) else textColor.copy(alpha = 0.55f),
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                            if (index < tocChapters.size - 1) {
                                HorizontalDivider(color = textColor.copy(alpha = 0.12f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun paginateContent(
    spineItems: List<EPUBParser.SpineItem>,
    linesPerPage: Int,
    charsPerLine: Int
): Pair<List<String>, Map<String, Int>> {
    val pages = mutableListOf<String>()
    val spineMap = mutableMapOf<String, Int>()
    val safeLinesPerPage = linesPerPage.coerceAtLeast(1)

    var currentPageLines = mutableListOf<String>()
    var currentLineCount = 0

    fun commitLine(line: String) {
        currentPageLines.add(line)
        currentLineCount++
        if (currentLineCount >= safeLinesPerPage) {
            pages.add(currentPageLines.joinToString("\n"))
            currentPageLines = mutableListOf()
            currentLineCount = 0
        }
    }

    fun addWordWithWrap(word: String) {
        if (word.length <= charsPerLine) {
            commitLine(word)
        } else {
            var remaining = word
            while (remaining.isNotEmpty()) {
                commitLine(remaining.take(charsPerLine))
                remaining = remaining.drop(charsPerLine)
            }
        }
    }

    for (spineItem in spineItems) {
        spineMap[spineItem.href] = pages.size
        val plainText = EPUBParser.htmlToPlainText(spineItem.htmlContent)
        val paragraphs = plainText.split("\n\n")

        for (paragraph in paragraphs) {
            val trimmedParagraph = paragraph.trim()
            if (trimmedParagraph.isEmpty()) continue
            val words = trimmedParagraph.split(Regex("\\s+")).filter { it.isNotEmpty() }
            var currentLine = ""

            for (word in words) {
                if (currentLine.isEmpty()) {
                    if (word.length > charsPerLine) addWordWithWrap(word) else currentLine = word
                } else {
                    val testLine = "$currentLine $word"
                    if (testLine.length <= charsPerLine) {
                        currentLine = testLine
                    } else {
                        commitLine(currentLine)
                        if (word.length > charsPerLine) {
                            addWordWithWrap(word)
                            currentLine = ""
                        } else {
                            currentLine = word
                        }
                    }
                }
            }
            if (currentLine.isNotEmpty()) commitLine(currentLine)
            if (currentLineCount in 1 until safeLinesPerPage) commitLine("")
        }
    }

    if (currentPageLines.isNotEmpty()) {
        pages.add(currentPageLines.joinToString("\n"))
    }

    return Pair(pages, spineMap)
}
