package com.dauvalter.mapflare.sample

/** The body of a successful answer. Throws for anything else. */
internal expect suspend fun httpGet(url: String): String
