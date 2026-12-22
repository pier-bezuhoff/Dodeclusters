package ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import domain.LoadingState
import domain.io.SharingManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.serializer
import ui.LifecycleEvent
import ui.editor.EditorScreenRoot
import ui.editor.KeyboardAction
import ui.settings.SettingsScreenRoot

@OptIn(ExperimentalSerializationApi::class)
@Suppress("ParamsComparedByRef")
@Composable
fun NavigationRoot(
    titleFlow: MutableStateFlow<String>,
    ddcFlow: StateFlow<LoadingState<String>?>,
    keyboardActions: SharedFlow<KeyboardAction>?,
    lifecycleEvents: SharedFlow<LifecycleEvent>,
    sharingManager: SharingManager?,
) {
    // this way of init preserves my sealed interface type
    val backStack: NavBackStack<Route> = rememberSerializable(serializer = serializer()) {
        NavBackStack(Route.Editor)
    }
    NavDisplay(
        backStack = backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Route.Editor> {
                EditorScreenRoot(
                    openSettings = {
                        if (backStack.lastOrNull() !is Route.Settings) {
                            backStack.add(Route.Settings)
                        }
                    },
                    ddcFlow = ddcFlow,
                    keyboardActions = keyboardActions,
                    lifecycleEvents = lifecycleEvents,
                    sharingManager = sharingManager,
                )
            }
            entry<Route.Settings> {
                SettingsScreenRoot(
                    close = {
                        // this prevents unexpected behaviour on double click
                        if (backStack.lastOrNull() is Route.Settings) {
                            backStack.removeLastOrNull()
                        }
                    },
                )
            }
        }
    )
}