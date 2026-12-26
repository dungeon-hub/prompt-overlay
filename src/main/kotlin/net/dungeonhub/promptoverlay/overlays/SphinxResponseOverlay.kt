package net.dungeonhub.promptoverlay.overlays

import net.dungeonhub.promptoverlay.api.render.ThreeActionsOverlay
import net.dungeonhub.promptoverlay.config.categories.OverlayCategory
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.awt.Color

class SphinxResponseOverlay(question: String, firstOption: String, secondOption: String, thirdOption: String) : ThreeActionsOverlay {
    override val borderColor: Color = Color(OverlayCategory.sphinxResponseColor)
    override val message = Component.literal("Sphinx question: $question")

    override val firstText = "[${firstOptionKey()}] $firstOption"
    override val secondText = "[${secondOptionKey()}] $secondOption"
    override val thirdText = "[${thirdOptionKey()}] $thirdOption"

    override fun firstOption() {
        Minecraft.getInstance().player?.connection?.sendCommand("sphinxanswer 0")
    }

    override fun secondOption() {
        Minecraft.getInstance().player?.connection?.sendCommand("sphinxanswer 1")
    }

    override fun thirdOption() {
        Minecraft.getInstance().player?.connection?.sendCommand("sphinxanswer 2")
    }
}
