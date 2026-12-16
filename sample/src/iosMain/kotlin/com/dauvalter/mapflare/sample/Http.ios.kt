package com.dauvalter.mapflare.sample

import kotlinx.cinterop.BetaInteropApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataTaskWithURL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(BetaInteropApi::class)
internal actual suspend fun httpGet(url: String): String = suspendCancellableCoroutine { continuation ->
    val task = NSURLSession.sharedSession.dataTaskWithURL(NSURL(string = url)) { data, response, error ->
        val status = (response as? NSHTTPURLResponse)?.statusCode
        val text = data?.let { NSString.create(it, NSUTF8StringEncoding) as String? }
        if (status == 200L && text != null) {
            continuation.resume(text)
        } else {
            continuation.resumeWithException(Exception(error?.localizedDescription ?: "HTTP $status"))
        }
    }
    continuation.invokeOnCancellation { task.cancel() }
    task.resume()
}
