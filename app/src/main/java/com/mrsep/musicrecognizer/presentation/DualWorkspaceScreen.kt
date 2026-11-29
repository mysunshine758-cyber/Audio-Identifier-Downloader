package com.mrsep.musicrecognizer.presentation

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.doOnAttach
import androidx.fragment.app.FragmentContainerView
import com.mrsep.musicrecognizer.R
import com.mrsep.musicrecognizer.feature.recognition.presentation.recognitionscreen.RecognitionRequest
import com.spotiflac.app.SpotiFLACBridge

enum class AppWorkspace {
    Audile,
    SpotiFLAC,
}

@Composable
internal fun DualWorkspaceScreen(
    activeWorkspace: AppWorkspace,
    onSelectWorkspace: (AppWorkspace) -> Unit,
    spotiFlacController: SpotiFLACBridge.HostController,
    unviewedTracksCount: State<Int>,
    pendingRecognitionRequest: RecognitionRequest?,
    setPendingRecognitionRequest: (RecognitionRequest?) -> Unit,
    shouldShowNavRail: Boolean,
    isExpandedScreen: Boolean,
    restoreState: Boolean,
    hideSplashScreen: () -> Unit,
) {
    val isAudile = activeWorkspace == AppWorkspace.Audile

    LaunchedEffect(activeWorkspace) {
        spotiFlacController.setWorkspaceActive(!isAudile)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        WorkspaceSwitchBar(
            activeWorkspace = activeWorkspace,
            onSelectWorkspace = onSelectWorkspace,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .consumeWindowInsets(
                    WindowInsets.statusBars.only(WindowInsetsSides.Top)
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isAudile) 1f else 0f)
                    .graphicsLayer { alpha = if (isAudile) 1f else 0f }
                    .then(if (!isAudile) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                AppNavigation(
                    unviewedTracksCount = unviewedTracksCount,
                    pendingRecognitionRequest = pendingRecognitionRequest,
                    setPendingRecognitionRequest = setPendingRecognitionRequest,
                    shouldShowNavRail = shouldShowNavRail,
                    isExpandedScreen = isExpandedScreen,
                    restoreState = restoreState,
                    hideSplashScreen = hideSplashScreen,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (!isAudile) 1f else 0f),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        FragmentContainerView(context).apply {
                            id = R.id.spotiflac_fragment_container
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            visibility = if (isAudile) View.GONE else View.VISIBLE
                            doOnAttach {
                                spotiFlacController.ensureFragmentAttached(id)
                            }
                        }
                    },
                    update = { container ->
                        container.visibility = if (isAudile) View.GONE else View.VISIBLE
                    },
                )
            }

            // Registered after AppNavigation so Back events route to SpotiFLAC first when active.
            BackHandler(enabled = !isAudile) {
                spotiFlacController.popFlutterRoute()
            }
        }
    }
}

@Composable
private fun WorkspaceSwitchBar(
    activeWorkspace: AppWorkspace,
    onSelectWorkspace: (AppWorkspace) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
            ) {
                AppWorkspace.entries.forEachIndexed { index, workspace ->
                    SegmentedButton(
                        selected = activeWorkspace == workspace,
                        onClick = { onSelectWorkspace(workspace) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = AppWorkspace.entries.size,
                        ),
                        icon = {},
                        label = {
                            Text(
                                text = when (workspace) {
                                    AppWorkspace.Audile -> "Audile"
                                    AppWorkspace.SpotiFLAC -> "SpotiFLAC"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }
}
