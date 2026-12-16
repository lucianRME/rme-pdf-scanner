package org.synapseworks.pageharbor.ui.home

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor

/** No Compose restoration of searches. Request that the keyboard not learn from these fields. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PrivateFindField(content: @Composable () -> Unit) {
    val privateInput = remember {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod { info ->
                request.createInputConnection(info).also {
                    info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
            }
        }
    }
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        InterceptPlatformTextInput(privateInput, content)
    }
}
