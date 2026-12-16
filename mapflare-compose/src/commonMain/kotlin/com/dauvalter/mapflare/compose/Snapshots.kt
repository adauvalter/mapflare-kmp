package com.dauvalter.mapflare.compose

import androidx.compose.ui.graphics.ImageBitmap
import com.dauvalter.mapflare.core.MapSnapshot

internal expect fun MapSnapshot.toImageBitmap(): ImageBitmap
