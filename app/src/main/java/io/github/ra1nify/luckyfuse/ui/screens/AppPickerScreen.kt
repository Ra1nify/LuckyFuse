package io.github.ra1nify.luckyfuse.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

private const val TAB_USER = 0
private const val TAB_SYSTEM = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerScreen(
    scopeViewModel: ScopeViewModel,
    onBack: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val allApps by scopeViewModel.allApps.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { scopeViewModel.ensureAllAppsLoaded() }

    var selectedTab by remember { mutableStateOf(TAB_USER) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filteredApps = remember(allApps, selectedTab, searchQuery) {
        val q = searchQuery.lowercase().trim()
        val isUserTab = selectedTab == TAB_USER
        allApps.filter { app ->
            val tabMatch = if (isUserTab) !app.isSystemApp else app.isSystemApp
            tabMatch && (q.isEmpty() ||
                    app.packageName.lowercase().contains(q) ||
                    app.appName.lowercase().contains(q))
        }
    }
    val selectedCount = selectedPackages.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_picker_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        selectedPackages = emptySet()
                        onBack()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                actions = {
                    if (selectedCount > 0) {
                        IconButton(onClick = {
                            val selected = selectedPackages.toList()
                            selectedPackages = emptySet()
                            onConfirm(selected)
                        }) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.app_picker_confirm),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // ── Search Bar ──
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(stringResource(R.string.app_picker_search))
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null
                    )
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            // ── Big Pill Toggle ──
            BigPillToggle(
                selectedIndex = selectedTab,
                options = listOf(
                    stringResource(R.string.app_picker_tab_user),
                    stringResource(R.string.app_picker_tab_system)
                ),
                onSelect = { selectedTab = it },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // ── App List ──
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally { width -> width * direction } + fadeIn()) togetherWith
                    (slideOutHorizontally { width -> -width * direction } + fadeOut())
                },
                label = "appList"
            ) { tab ->
                // Capture the list for this tab+query so the exiting page keeps its own
                // content during the transition instead of instantly adopting the new one.
                val tabApps = remember(tab, searchQuery) { filteredApps }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tabApps, key = { it.packageName }) { appInfo ->
                        val isSel = appInfo.packageName in selectedPackages
                        AppListItem(
                            appInfo = appInfo,
                            isSelected = isSel,
                            onToggle = {
                                selectedPackages = selectedPackages.let { current ->
                                    if (appInfo.packageName in current) current - appInfo.packageName
                                    else current + appInfo.packageName
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ── Big Pill Toggle ──
@Composable
private fun BigPillToggle(
    selectedIndex: Int,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var containerWidth by remember { mutableStateOf(0f) }
    val tabWidth = if (containerWidth > 0f) containerWidth / options.size else 0f

    var isDragging by remember { mutableStateOf(false) }
    var dragAccumulated by remember { mutableStateOf(0f) }

    val liveOffsetPx = (tabWidth * selectedIndex + dragAccumulated)
        .coerceIn(0f, (containerWidth - tabWidth).coerceAtLeast(0f))
    val animatedOffset by animateDpAsState(
        targetValue = with(density) { liveOffsetPx.toDp() },
        animationSpec = spring(dampingRatio = 0.7f, stiffness = if (isDragging) 1200f else 400f),
        label = "pillOffset"
    )

    val indicatorWidth by animateDpAsState(
        targetValue = if (containerWidth > 0f) {
            with(density) { (containerWidth / options.size).toDp() }
        } else 0.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "indicatorWidth"
    )

    val targetScale = if (isDragging) 1.08f else 1f
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "pillScale"
    )

    Box(
        modifier = modifier
            .height(56.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .pointerInput(selectedIndex, options.size) {
                detectDragGestures(
                    onDragStart = {
                        isDragging = true
                        dragAccumulated = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulated += dragAmount.x
                    },
                    onDragEnd = {
                        isDragging = false
                        if (containerWidth > 0f) {
                            val cw = containerWidth
                            val finalPos = cw / options.size * selectedIndex + dragAccumulated
                            val newIndex = if (finalPos < cw / 2f) 0 else 1
                            if (newIndex != selectedIndex) {
                                onSelect(newIndex)
                            }
                        }
                        dragAccumulated = 0f
                    },
                    onDragCancel = {
                        isDragging = false
                        dragAccumulated = 0f
                    }
                )
            },
        contentAlignment = Alignment.TopStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .offset(x = animatedOffset)
                .width(indicatorWidth)
                .scale(animatedScale)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { width ->
                    val newWidth = width.width.toFloat()
                    if (newWidth != containerWidth) containerWidth = newWidth
                },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected)
                            MaterialTheme.colorScheme.onSecondaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ── App List Item ──
@Composable
private fun AppListItem(
    appInfo: io.github.ra1nify.luckyfuse.viewmodel.AllAppInfo,
    isSelected: Boolean,
    onToggle: () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (isSelected) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 400f),
        label = "flipRotation"
    )

    val border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        shape = MaterialTheme.shapes.medium,
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Rotatable icon
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    },
                contentAlignment = Alignment.Center
            ) {
                if (rotation < 90f) {
                    if (appInfo.icon != null) {
                        Image(
                            bitmap = appInfo.icon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (rotation >= 90f) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .graphicsLayer { rotationY = -rotation },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = Color(0xFF4CAF50)
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appInfo.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = appInfo.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
