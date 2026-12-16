package org.pocketpad.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import org.pocketpad.app.qr.QrEncoder
import org.pocketpad.app.session.InviteCodec

/**
 * Draws the invitation as a QR code. It is always black on white, also in the dark theme, because scanners need
 * that contrast. The screen is protected against screenshots, so only a camera pointed at it can copy it.
 */
@Composable
fun QrCodeImage(inviteText: String, modifier: Modifier = Modifier) {
    val matrix = remember(inviteText) { QrEncoder.encode(InviteCodec.toQrText(inviteText)) }
    Canvas(modifier = modifier.aspectRatio(1f).background(Color.White)) {
        val cell = size.width / matrix.size
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) {
                    // A little overlap avoids thin light lines between neighbouring modules.
                    drawRect(color = Color.Black, topLeft = Offset(x * cell, y * cell), size = Size(cell + 0.6f, cell + 0.6f))
                }
            }
        }
    }
}
