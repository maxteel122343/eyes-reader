package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.expressions.ExpressionsScreen
import com.example.ui.expressions.ExpressionsViewModel
import com.example.ui.gestures.GesturesScreen
import com.example.ui.gestures.GesturesViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo950
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import com.example.vision.MediaPipeVisionManager

enum class VibeVizTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    EXPRESSIONS(
        route = "expressions",
        labelRes = R.string.tab_expressions,
        selectedIcon = Icons.Rounded.Face,
        unselectedIcon = Icons.Outlined.Face,
        testTag = "nav_tab_expressions",
    ),
    GESTURES(
        route = "gestures",
        labelRes = R.string.tab_gestures,
        selectedIcon = Icons.Rounded.PanTool,
        unselectedIcon = Icons.Outlined.PanTool,
        testTag = "nav_tab_gestures",
    ),
    READER(
        route = "reader",
        labelRes = R.string.tab_reader,
        selectedIcon = Icons.Rounded.AutoStories,
        unselectedIcon = Icons.Outlined.AutoStories,
        testTag = "nav_tab_reader",
    ),
}

@Composable
fun VibeVizApp() {
    val context = LocalContext.current
    val visionManager = remember(context) { MediaPipeVisionManager(context.applicationContext) }

    val expressionsViewModel: ExpressionsViewModel = viewModel()
    val gesturesViewModel: GesturesViewModel = viewModel()
    val readerViewModel: ReaderViewModel = viewModel()

    var currentTab by rememberSaveable { mutableStateOf(VibeVizTab.EXPRESSIONS) }

    DisposableEffect(visionManager) {
        onDispose {
            visionManager.release()
        }
    }

    // Back from secondary tabs returns to Expressions dashboard cleanly.
    BackHandler(enabled = currentTab != VibeVizTab.EXPRESSIONS) {
        currentTab = VibeVizTab.EXPRESSIONS
    }

    val backgroundBrush = Brush.verticalGradient(
        colors = listOf(Slate900, Slate950, Slate950),
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush),
    ) {
        val useRail = maxWidth >= 680.dp

        if (useRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                NavigationRail(
                    containerColor = Slate900,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(Modifier.size(16.dp))
                    Text(
                        text = "VV",
                        style = MaterialTheme.typography.titleLarge,
                        color = Indigo400,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Indigo950)
                            .border(1.dp, Indigo400.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.size(20.dp))
                    VibeVizTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = Indigo400,
                                selectedTextColor = Indigo400,
                                indicatorColor = Indigo950,
                                unselectedIconColor = Slate400,
                                unselectedTextColor = Slate400,
                            ),
                            modifier = Modifier.testTag(tab.testTag),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    TabContent(
                        currentTab = currentTab,
                        expressionsViewModel = expressionsViewModel,
                        gesturesViewModel = gesturesViewModel,
                        readerViewModel = readerViewModel,
                        visionManager = visionManager,
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = Slate900,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        VibeVizTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Indigo400,
                                    selectedTextColor = Indigo400,
                                    indicatorColor = Indigo950,
                                    unselectedIconColor = Slate400,
                                    unselectedTextColor = Slate400,
                                ),
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    TabContent(
                        currentTab = currentTab,
                        expressionsViewModel = expressionsViewModel,
                        gesturesViewModel = gesturesViewModel,
                        readerViewModel = readerViewModel,
                        visionManager = visionManager,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    currentTab: VibeVizTab,
    expressionsViewModel: ExpressionsViewModel,
    gesturesViewModel: GesturesViewModel,
    readerViewModel: ReaderViewModel,
    visionManager: MediaPipeVisionManager,
) {
    when (currentTab) {
        VibeVizTab.EXPRESSIONS -> ExpressionsScreen(
            viewModel = expressionsViewModel,
            visionManager = visionManager,
        )
        VibeVizTab.GESTURES -> GesturesScreen(
            viewModel = gesturesViewModel,
            visionManager = visionManager,
        )
        VibeVizTab.READER -> ReaderScreen(
            viewModel = readerViewModel,
            visionManager = visionManager,
        )
    }
}
