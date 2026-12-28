package com.github.eischet.janitoridea

import com.intellij.openapi.util.IconLoader
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.icons.toStrokeIcon
import java.awt.Color
import java.awt.image.BufferedImage
import javax.swing.JLabel

class JanitorIconsTest : BasePlatformTestCase() {

    /** The IDE paints the icon of the active tool window white, on its accent color. */
    fun testHeartIsVisibleWhenTheToolWindowIsActive() {
        IconLoader.activate()
        try {
            listOf("janitor_tool.svg", "janitor_tool_dark.svg").forEach { name ->
                val icon = toStrokeIcon(IconLoader.findIcon(javaClass.getResource("/icons/$name")!!)!!, Color.WHITE)
                val image = BufferedImage(icon.iconWidth, icon.iconHeight, BufferedImage.TYPE_INT_ARGB)
                val graphics = image.createGraphics()
                graphics.color = Color.BLUE
                graphics.fillRect(0, 0, image.width, image.height)
                icon.paintIcon(JLabel(), graphics, 0, 0)
                graphics.dispose()

                assertEquals("circle of $name", Color.WHITE, Color(image.getRGB(image.width / 2, 1)))
                assertEquals("heart of $name", Color.BLUE, Color(image.getRGB(image.width / 2, image.height / 2)))
            }
        } finally {
            IconLoader.deactivate()
        }
    }
}
