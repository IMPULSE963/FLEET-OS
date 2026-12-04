package com.example.ui.map

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import com.example.data.weather.WeatherRadarFrame
import com.example.data.weather.WeatherRadarMetadata
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.overlay.TilesOverlay

/**
 * Wraps an osmdroid [TilesOverlay] and its [MapTileProviderBasic] for live RainViewer
 * precipitation heatmap tiles with controllable alpha transparency and clean lifecycle detachment.
 */
class WeatherOverlayHandle(
    val frameTimestampSeconds: Long,
    val tileProvider: MapTileProviderBasic,
    val overlay: TilesOverlay
) {
    fun applyOpacity(opacity: Float) {
        val alphaScale = opacity.coerceIn(0.20f, 0.95f)
        val matrix = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, alphaScale, 0f
            )
        )
        overlay.setColorFilter(ColorMatrixColorFilter(matrix))
    }

    fun detach() {
        runCatching { tileProvider.detach() }
    }
}

object WeatherOverlayHelper {

    fun createRadarOverlay(
        context: Context,
        metadata: WeatherRadarMetadata,
        frame: WeatherRadarFrame,
        opacity: Float
    ): WeatherOverlayHandle {
        val tileSource = object : OnlineTileSourceBase(
            "RainViewerRadar_${frame.timestampSeconds}",
            0,
            WeatherRadarMetadata.MAX_FREE_TIER_ZOOM,
            WeatherRadarMetadata.TILE_SIZE,
            ".png",
            arrayOf(metadata.host)
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val zoom = MapTileIndex.getZoom(pMapTileIndex)
                val x = MapTileIndex.getX(pMapTileIndex)
                val y = MapTileIndex.getY(pMapTileIndex)
                return metadata.buildTileUrl(frame, zoom, x, y)
            }
        }

        val tileProvider = MapTileProviderBasic(context.applicationContext, tileSource)
        val tilesOverlay = TilesOverlay(tileProvider, context.applicationContext).apply {
            loadingBackgroundColor = AndroidColor.TRANSPARENT
            loadingLineColor = AndroidColor.TRANSPARENT
        }

        return WeatherOverlayHandle(
            frameTimestampSeconds = frame.timestampSeconds,
            tileProvider = tileProvider,
            overlay = tilesOverlay
        ).apply {
            applyOpacity(opacity)
        }
    }
}
