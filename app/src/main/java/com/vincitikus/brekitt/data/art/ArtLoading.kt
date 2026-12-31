package com.vincitikus.brekitt.data.art

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import okio.Buffer

/** Lets every picture on screen that has a web address come from the [ArtStore]. */
class ArtFetcher(private val url: String, private val options: Options, private val store: ArtStore) : Fetcher {
    override suspend fun fetch(): FetchResult =
        SourceFetchResult(ImageSource(Buffer().write(store.load(url)), options.fileSystem), mimeType = null, dataSource = DataSource.DISK)

    class Factory(private val store: () -> ArtStore) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.isWeb) ArtFetcher(data.toString(), options, store()) else null
    }
}

/** Pictures in memory go by the same name as on the device. */
class ArtKeyer(private val store: () -> ArtStore) : Keyer<Uri> {
    override fun key(data: Uri, options: Options): String? = if (data.isWeb) store().keyOf(data.toString()) else null
}

private val Uri.isWeb get() = scheme == "http" || scheme == "https"

fun ImageLoader.Builder.artFrom(store: () -> ArtStore): ImageLoader.Builder = components {
    add(ArtKeyer(store))
    add(ArtFetcher.Factory(store))
}.diskCache(null)

/** Drops what is in memory of a picture that changed on the server, so its next showing is the new one. */
fun ImageLoader.forgetArt(key: String) {
    val memory = memoryCache ?: return
    memory.keys.filter { it.key == key }.forEach(memory::remove)
}
