package net.dungeonhub.promptoverlay.enums

import net.dungeonhub.promptoverlay.feature.ChatHandler
import net.dungeonhub.promptoverlay.feature.OverlayFeature
import net.dungeonhub.promptoverlay.feature.PromptQueueManager
import net.dungeonhub.promptoverlay.overlays.SphinxResponseOverlay
import net.minecraft.SharedConstants
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import org.mockito.Mockito.mock
import java.lang.reflect.Field
import java.util.LinkedList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SphinxHistoryVerificationTest {
    private val minecraftInstanceField: Field = Minecraft::class.java.getDeclaredField("instance").apply {
        trySetAccessible()
    }
    private val historyField: Field = ChatHandler::class.java.getDeclaredField("messageHistory").apply {
        trySetAccessible()
    }
    private var previousMinecraft: Minecraft? = null
    private val queue by lazy {
        OverlayFeature::class.java.getDeclaredField("queue").apply { trySetAccessible() }
            .get(null) as PromptQueueManager
    }

    @BeforeTest
    fun setup() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        previousMinecraft = minecraftInstanceField.get(null) as? Minecraft
        minecraftInstanceField.set(null, mock(Minecraft::class.java))
        history().clear()
        clearOverlay()
    }

    @AfterTest
    fun cleanup() {
        clearOverlay()
        history().clear()
        minecraftInstanceField.set(null, previousMinecraft)
    }

    @Test
    fun `extracts a standard prompt and preserves answer formatting`() {
        val overlay = runPrompt(
            "Question",
            "Who owns the Gold Essence Shop?",
            "",
            "§7   A) §cGemma",
            "§7   B) §cKing Midas",
            "§7   C) §a§nMarigold",
            ""
        )

        assertOverlay(overlay)
    }

    @Test
    fun `finds a prompt block beyond seven preceding messages`() {
        val overlay = runPrompt(
            "Question",
            "Who owns the Gold Essence Shop?",
            "extra 1",
            "extra 2",
            "extra 3",
            "extra 4",
            "",
            "§7   A) §cGemma",
            "§7   B) §cKing Midas",
            "§7   C) §a§nMarigold",
            ""
        )

        assertOverlay(overlay)
    }

    @Test
    fun `deduplicates identical answers while preserving formatting`() {
        val overlay = runPrompt(
            "Question",
            "Who owns the Gold Essence Shop?",
            "",
            "§7   A) §cGemma",
            "§7   A) §cGemma",
            "§7   B) §cKing Midas",
            "§7   B) §cKing Midas",
            "§7   C) §a§nMarigold",
            "§7   C) §a§nMarigold",
            ""
        )

        assertOverlay(overlay)
    }

    @Test
    fun `rejects conflicting answers for the same letter`() {
        val accepted = runAction(
            listOf(
                "Question",
                "Who owns the Gold Essence Shop?",
                "§7   A) §cGemma",
                "§7   A) §cKing Midas",
                "§7   B) §cKing Midas",
                "§7   C) §a§nMarigold",
                ""
            )
        )

        assertFalse(accepted)
        assertNull(OverlayFeature.currentOverlay)
    }

    private fun runPrompt(vararg precedingMessages: String): SphinxResponseOverlay {
        assertTrue(runAction(precedingMessages.toList()))
        return assertIs<SphinxResponseOverlay>(OverlayFeature.currentOverlay)
    }

    private fun runAction(precedingMessages: List<String>): Boolean {
        val current = Component.literal("Click your response to answer!")
        val messages = precedingMessages.map { Component.literal(it) } + current
        history().addAll(messages.reversed())

        val result = ChatRegex.SphinxResponse.regex.find(current.string)!!
        return ChatRegex.SphinxResponse.action(current, result)
    }

    private fun assertOverlay(overlay: SphinxResponseOverlay) {
        assertEquals("Sphinx question: Who owns the Gold Essence Shop?", overlay.message.string)
        assertEquals("§cGemma", overlay.firstText.substringAfter("] "))
        assertEquals("§cKing Midas", overlay.secondText.substringAfter("] "))
        assertEquals("§a§nMarigold", overlay.thirdText.substringAfter("] "))
    }

    private fun clearOverlay() {
        OverlayFeature.removeOverlay(RemoveType.Dismiss)
        queue.outgoingPrompt()?.let { queue.completeExit(it.id) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun history(): LinkedList<Component> = historyField.get(null) as LinkedList<Component>
}
