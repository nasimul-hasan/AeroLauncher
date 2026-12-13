package com.example.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppEntry
import com.example.data.IconShape
import com.example.data.T9AppIndex
import com.example.ui.components.AppIconTile
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private val T9SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val T9KeyShape = RoundedCornerShape(16.dp)
private val T9SearchBarShape = RoundedCornerShape(18.dp)

private data class T9KeySpec(val digit: String, val letters: String)

private val T9_KEYPAD_ROWS = listOf(
    listOf(T9KeySpec("1", ""), T9KeySpec("2", "ABC"), T9KeySpec("3", "DEF")),
    listOf(T9KeySpec("4", "GHI"), T9KeySpec("5", "JKL"), T9KeySpec("6", "MNO")),
    listOf(T9KeySpec("7", "PQRS"), T9KeySpec("8", "TUV"), T9KeySpec("9", "WXYZ"))
)

/**
 * Keyboard-First Instant App Search Overlay (with optional 1-tap T9 keypad toggle).
 * Split into focused sub-composables so ART never JIT-stalls on first open, and defers
 * soft-keyboard focus slightly so Frame 1-6 spring frames draw at 60fps before IME spawn.
 */
@Composable
fun T9SearchOverlay(
    t9Index: T9AppIndex,
    fallbackApps: List<AppEntry> = emptyList(),
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    onDismiss: () -> Unit,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit
) {
    val sheetSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val sheetBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var useQwertyMode by remember { mutableStateOf(true) }
    var isClosing by remember { mutableStateOf(false) }

    val requestDismiss = remember(onDismiss) {
        {
            if (!isClosing) {
                keyboardController?.hide()
                isClosing = true
            }
        }
    }
    BackHandler(onBack = requestDismiss)

    // Defer IME spawn by 130ms so the sheet's opening frames render cleanly before Android
    // launches the keyboard window and triggers an imePadding() relayout.
    LaunchedEffect(useQwertyMode) {
        if (useQwertyMode) {
            delay(130L)
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        } else {
            keyboardController?.hide()
        }
    }

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = 380f,
        dampingRatio = 0.82f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    val results = remember(t9Index, fallbackApps, query) {
        val indexed = t9Index.search(query, limit = 20)
        if (indexed.isNotEmpty() || t9Index !== T9AppIndex.EMPTY || fallbackApps.isEmpty()) {
            indexed
        } else if (query.isBlank()) {
            fallbackApps.take(20)
        } else {
            val q = query.trim()
            fallbackApps.filter {
                it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
            }.take(20)
        }
    }

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = springProgressState.value.coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = 0.58f * p))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = requestDismiss
            )
            .statusBarsPadding()
            .imePadding()
            .testTag("t9_search_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = springProgressState.value.coerceIn(0f, 1f)
                    alpha = p
                    val s = 0.93f + 0.07f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * 64f
                }
                .clip(T9SheetShape)
                .background(sheetSurface)
                .border(1.dp, sheetBorder, T9SheetShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            T9SearchBarRow(
                query = query,
                useQwertyMode = useQwertyMode,
                focusRequester = focusRequester,
                onQueryChange = { query = it },
                onClearQuery = { query = "" },
                onToggleMode = {
                    query = ""
                    useQwertyMode = !useQwertyMode
                },
                onLaunchTopMatch = {
                    results.firstOrNull()?.let { top ->
                        keyboardController?.hide()
                        onDismiss()
                        onLaunchApp(top.packageName, null)
                    }
                },
                onDismiss = requestDismiss
            )

            Spacer(modifier = Modifier.height(12.dp))

            T9ResultsGrid(
                query = query,
                results = results,
                useQwertyMode = useQwertyMode,
                iconProvider = iconProvider,
                iconCacheVersion = iconCacheVersion,
                iconShape = iconShape,
                onLaunchApp = { pkg, bounds ->
                    keyboardController?.hide()
                    onDismiss()
                    onLaunchApp(pkg, bounds)
                },
                onLongPressApp = onLongPressApp
            )

            if (!useQwertyMode) {
                Spacer(modifier = Modifier.height(10.dp))
                T9DialpadSection(
                    query = query,
                    hasResults = results.isNotEmpty(),
                    view = view,
                    onAppendDigit = { digit -> query += digit },
                    onBackspace = { if (query.isNotEmpty()) query = query.dropLast(1) },
                    onSwitchQwerty = {
                        query = ""
                        useQwertyMode = true
                    },
                    onGoTopMatch = {
                        results.firstOrNull()?.let { top ->
                            onDismiss()
                            onLaunchApp(top.packageName, null)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun T9SearchBarRow(
    query: String,
    useQwertyMode: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onToggleMode: () -> Unit,
    onLaunchTopMatch: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (useQwertyMode) {
            var isFocused by remember { mutableStateOf(false) }
            val inputTextStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(T9SearchBarShape)
                    .background(ObsidianCard)
                    .border(
                        1.dp,
                        if (isFocused || query.isNotEmpty()) accent else ObsidianBorder,
                        T9SearchBarShape
                    )
                    .padding(start = 14.dp, end = if (query.isNotEmpty()) 4.dp else 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search apps",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f)
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search apps…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = inputTextStyle,
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onLaunchTopMatch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused }
                            .testTag("t9_qwerty_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = onClearQuery,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("t9_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(T9SearchBarShape)
                    .background(ObsidianCard)
                    .border(
                        1.dp,
                        if (query.isNotEmpty()) accent else ObsidianBorder,
                        T9SearchBarShape
                    )
                    .padding(horizontal = 14.dp)
                    .testTag("t9_query_display")
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "T9 App Search",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (query.isEmpty()) "T9 Search (e.g. 942 = WhatsApp)" else query,
                    style = if (query.isEmpty()) {
                        MaterialTheme.typography.bodyMedium
                    } else {
                        MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp
                        )
                    },
                    color = if (query.isEmpty()) TextSecondary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = onClearQuery,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("t9_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear T9 query",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.42f), CircleShape)
                .clickable(onClick = onToggleMode)
                .testTag(if (useQwertyMode) "t9_switch_dialpad" else "t9_switch_qwerty")
        ) {
            Text(
                text = if (useQwertyMode) "T9" else "ABC",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent
            )
        }

        Spacer(modifier = Modifier.width(6.dp))
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(ObsidianCard)
                .testTag("t9_close_button")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close Search",
                tint = TextPrimary
            )
        }
    }
}

@Composable
private fun T9ResultsGrid(
    query: String,
    results: List<AppEntry>,
    useQwertyMode: Boolean,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit
) {
    if (results.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        ) {
            Text(
                text = "No apps match \"$query\"",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(if (useQwertyMode) 220.dp else 164.dp)
                .testTag("t9_results_grid")
        ) {
            items(results, key = { it.packageName }) { app ->
                AppIconTile(
                    app = app,
                    iconProvider = iconProvider,
                    iconCacheVersion = iconCacheVersion,
                    iconShape = iconShape,
                    iconSize = 46.dp,
                    onClick = { onLaunchApp(app.packageName, null) },
                    onClickWithBounds = { bounds -> onLaunchApp(app.packageName, bounds) },
                    onLongClick = { bounds -> onLongPressApp(app, bounds) }
                )
            }
        }
    }
}

@Composable
private fun T9DialpadSection(
    query: String,
    hasResults: Boolean,
    view: View,
    onAppendDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onSwitchQwerty: () -> Unit,
    onGoTopMatch: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        verticalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        T9_KEYPAD_ROWS.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                row.forEach { keySpec ->
                    T9DialpadKey(
                        digit = keySpec.digit,
                        letters = keySpec.letters,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onAppendDigit(keySpec.digit)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(T9KeyShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.4f), T9KeyShape)
                    .clickable(onClick = onSwitchQwerty)
            ) {
                Text(
                    text = "ABC",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }

            T9DialpadKey(
                digit = "0",
                letters = "GO",
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (query.isNotEmpty() && hasResults) {
                        onGoTopMatch()
                    } else {
                        onAppendDigit("0")
                    }
                },
                modifier = Modifier.weight(1f)
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(T9KeyShape)
                    .background(ObsidianCard)
                    .border(1.dp, ObsidianBorder, T9KeyShape)
                    .clickable {
                        if (query.isNotEmpty()) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onBackspace()
                        }
                    }
                    .testTag("t9_backspace")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Backspace",
                    tint = if (query.isNotEmpty()) TextPrimary else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun T9DialpadKey(
    digit: String,
    letters: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(50.dp)
            .clip(T9KeyShape)
            .background(ObsidianCard)
            .border(1.dp, ObsidianBorder, T9KeyShape)
            .clickable(onClick = onClick)
            .testTag("t9_key_$digit")
    ) {
        Text(
            text = digit,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            ),
            color = TextPrimary
        )
        if (letters.isNotEmpty()) {
            Text(
                text = letters,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    letterSpacing = 1.sp
                ),
                color = TextSecondary
            )
        }
    }
}
