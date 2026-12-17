@file:OptIn(ExperimentalWasmJsInterop::class)

package com.dauvalter.mapflare.sample

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js

internal actual suspend fun httpGet(url: String): String = suspendCancellableCoroutine { continuation ->
    get(
        url,
        onText = { if (continuation.isActive) continuation.resume(it) },
        onError = { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) },
    )
}

private fun get(url: String, onText: (String) -> Unit, onError: (String) -> Unit): Unit = js(
    """{
        fetch(url).then((answer) => {
            if (!answer.ok) throw new Error("HTTP " + answer.status);
            return answer.text();
        }).then(onText, (error) => onError(String(error)));
    }""",
)
