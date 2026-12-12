package net.dungeonhub.promptoverlay.overlays

import net.dungeonhub.promptoverlay.api.render.ZeroActionsOverlay
import net.dungeonhub.promptoverlay.config.categories.OverlayCategory
import net.minecraft.network.chat.Component
import java.awt.Color

class UmberellaReminderOverlay : ZeroActionsOverlay {
    override val borderColor: Color = Color(OverlayCategory.umberellaReminderColor)
    override val message = Component.literal("Your Umberella despawned")
}