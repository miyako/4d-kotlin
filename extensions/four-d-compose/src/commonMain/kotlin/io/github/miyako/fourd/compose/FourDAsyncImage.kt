package io.github.miyako.fourd.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.FourDEntity
import org.jetbrains.skia.Image as SkiaImage

/**
 * Displays a deferred 4D image using the SDK's authenticated transport. The bytes are
 * fetched through [FourDEntity.download], which resolves the deferred URI and reuses the
 * session cookie lifecycle. No separate unauthenticated HTTP client is involved.
 */
@Composable
fun FourDAsyncImage(
    entity: FourDEntity,
    attribute: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    loading: @Composable () -> Unit = {},
    errorContent: @Composable (FourDError) -> Unit = {},
) {
    var bitmap by remember(entity.key, attribute) { mutableStateOf<ImageBitmap?>(null) }
    var failure by remember(entity.key, attribute) { mutableStateOf<FourDError?>(null) }
    var loadingImage by remember(entity.key, attribute) { mutableStateOf(true) }

    LaunchedEffect(entity.key, attribute, entity.stamp) {
        loadingImage = true
        failure = null
        try {
            val bytes = entity.download(attribute)
            bitmap = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        } catch (e: FourDException) {
            failure = e.error
        } catch (t: Throwable) {
            failure = FourDError.Serialization(t.message ?: "Unable to decode the image")
        } finally {
            loadingImage = false
        }
    }

    Box(modifier) {
        val image = bitmap
        when {
            image != null -> Image(
                bitmap = image,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
            )
            failure != null -> errorContent(failure!!)
            loadingImage -> loading()
        }
    }
}
