package net.dungeonhub.promptoverlay.overlays

import net.dungeonhub.promptoverlay.api.render.AcceptableOverlay
import net.dungeonhub.promptoverlay.api.render.OneActionOverlay
import net.dungeonhub.promptoverlay.config.categories.OverlayCategory
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.awt.Color

class BestiaryMilestoneClaimOverlay(val amount: Int?) : AcceptableOverlay, OneActionOverlay {
    override fun accept() {
        Minecraft.getInstance().execute {
            Minecraft.getInstance().player?.connection?.sendCommand("bemilestones")
        }
    }

    override val borderColor get() = Color(OverlayCategory.bestiaryMilestoneClaimColor)
    override val message get() = Component.literal("Claim your ${if(amount != null) "$amount " else ""}pending Bestiary Milestones")
    override val firstText get() = "[${acceptKey()}] Open claim menu"
}