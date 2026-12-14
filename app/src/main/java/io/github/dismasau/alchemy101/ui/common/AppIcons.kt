package io.github.dismasau.alchemy101.ui.common

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

object AppIcons {
    /** A barcode: bars of mixed widths. The core icon set has none. */
    val Barcode: ImageVector by lazy {
        materialIcon(name = "Barcode") {
            materialPath {
                // Left edge and width of each bar, on the 24 x 24 grid.
                listOf(2f to 2f, 5f to 1f, 7f to 2f, 10.5f to 1f, 12.5f to 3f, 16.5f to 1f, 18.5f to 1f, 20.5f to 1.5f)
                    .forEach { (x, width) ->
                        moveTo(x, 5f)
                        horizontalLineToRelative(width)
                        verticalLineToRelative(14f)
                        horizontalLineToRelative(-width)
                        close()
                    }
            }
        }
    }
}
