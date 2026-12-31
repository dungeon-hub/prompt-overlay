package net.dungeonhub.promptoverlay.enums

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.dungeonhub.promptoverlay.config.categories.FeaturesCategory
import net.dungeonhub.promptoverlay.config.categories.FeaturesToggle
import net.dungeonhub.promptoverlay.feature.ChatHandler
import net.dungeonhub.promptoverlay.feature.OverlayFeature
import net.dungeonhub.promptoverlay.feature.ScheduleHandler
import net.dungeonhub.promptoverlay.overlays.*
import net.dungeonhub.promptoverlay.overlays.cubecraft.CubeCraftPartyInviteOverlay
import net.dungeonhub.promptoverlay.util.MessageUtil.sendInfo
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.contents.PlainTextContents
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

enum class ChatRegex(val regex: Regex, val enabled: () -> Boolean = { true }, val action: (message: Component, result: MatchResult) -> Boolean) {
    AbiphoneCall(Regex("✆ RING... RING... RING..."), FeaturesToggle::abiphoneCalls, action=action@{ message, _ ->
        val command = findClickCommand(message) { it.contains("[PICK UP]") } ?: return@action false
        val caller = extractAbiphoneCaller()?.let(this::formatMessageWithColor)

        if(caller != null) {
            if(!FeaturesCategory.allSeenAbiphoneContacts.contains(caller)) {
                val newSeen = FeaturesCategory.allSeenAbiphoneContacts.toMutableList()
                newSeen += caller
                FeaturesCategory.allSeenAbiphoneContacts = newSeen.toTypedArray()
            }
        }

        if(!FeaturesCategory.ignoredContacts.contains(caller)) {
            OverlayFeature.setOverlay(AbiphoneCallOverlay(caller, command))
        }
        true
    }),
    AreaDiscovery(Regex("^ ?NEW AREA DISCOVERED!"), FeaturesToggle::areaDiscovery, action={ _, _ ->
        ScheduleHandler.scheduler.launch {
            delay(10.milliseconds)

            val latestMessages = ChatHandler.getLastMessages(25, false)

            val areaDiscoveryIndex = latestMessages.indexOfFirst {
                it.string.trim() == "NEW AREA DISCOVERED!"
            }

            if(areaDiscoveryIndex == -1) {
                logger.sendInfo("Didn't find an Area Discovery Message, skipping this area")
                return@launch
            }

            val messages = latestMessages.subList(0, areaDiscoveryIndex + 1).dropWhile {
                it.string.trim() != "NEW AREA DISCOVERED!" &&
                        !it.string.trim().startsWith("■") &&
                        !it.string.trim().startsWith("\uE067")
            }.takeWhile {
                it.string.trim() == "NEW AREA DISCOVERED!" ||
                        it.string.trim().isEmpty() ||
                        it.string.trim().startsWith("■") ||
                        it.string.trim().startsWith("\uE067")
            }.filter {
                it.string.trim().isNotEmpty()
            }

            if(messages.size < 2) {
                logger.sendInfo("Read not enough messages, only ${messages.size}/2")
                return@launch
            }

            val areaDiscoveryMessage = messages[messages.size - 1]
            val areaName = messages[messages.size - 2]
            val areaTasks = messages.reversed().drop(2)
            val title = Component.empty().append(areaDiscoveryMessage).append(areaName)

            val taskList = areaTasks.fold(Component.empty()) { result, task ->
                if (result == Component.empty()) result.append(task)
                else result.append(Component.literal("\n")).append(task)
            }

            if(areaTasks.isEmpty() || taskList.string.trim().isEmpty()) {
                OverlayFeature.setOverlay(AreaDiscoveryOverlay(areaDiscoveryMessage, areaName))
            } else {
                OverlayFeature.setOverlay(AreaDiscoveryOverlay(title, taskList))
            }
        }
        true
    }),
    BestiaryMilestoneClaim(Regex("§6§lCLICK HERE§e to claim them!"), FeaturesToggle::bestiaryMilestoneClaim, action=action@{ message, _ ->
        findClickCommand(message) { it == "/bemilestones" } ?: return@action false

        val amount = ChatHandler.getLastMessages(1, skipCurrent = true).firstOrNull()?.let {
            ChatFormatting.stripFormatting(it.string)?.trim()
        }?.let { text ->
            bestiaryMilestoneAmountPattern.find(text)?.groups?.get("amount")?.value?.toIntOrNull()
        }
        OverlayFeature.setOverlay(BestiaryMilestoneClaimOverlay(amount))
        true
    }),
    CatacombsRequeue(Regex("Click §e§lHERE §7to re-queue into (§c§lMM§c |§c§a)The Catacombs"), FeaturesToggle::catacombsRequeue, action=action@{ message, _ ->
        val (type, floor) = extractCatacombsInfo(message) ?: return@action false

        OverlayFeature.setOverlay(CatacombsRequeueOverlay("$type $floor"))
        true
    }),
    CubeCraftCommands(Regex("ACCEPT \\| DENY"), action=action@{ message, _ ->
        val acceptComponent = findComponent(message) { it.string == "ACCEPT" && (it.style.clickEvent as? ClickEvent.RunCommand)?.command?.startsWith("/") ?: false } ?: return@action false
        val acceptCommand = (acceptComponent.style.clickEvent as? ClickEvent.RunCommand)?.command ?: return@action false

        if(acceptCommand.startsWith("/friend accept ") && FeaturesToggle.friendRequest) {
            val player = acceptCommand.removePrefix("/friend accept ")

            OverlayFeature.setOverlay(FriendRequestOverlay(player))
            return@action true
        }

        if(acceptCommand.startsWith("/party accept") && FeaturesToggle.partyInvites) {
            val player = acceptCommand.removePrefix("/party accept ")

            OverlayFeature.setOverlay(CubeCraftPartyInviteOverlay(player))
            return@action true
        }
        false
    }),
    DismissableNotification(Regex(""), FeaturesToggle::dismissableNotification, action=action@{ message, _ ->
        val dismissCommand = findClickCommand(message) { it.startsWith("/dismissnotification ") } ?: return@action false

        OverlayFeature.setOverlay(DismissableNotificationOverlay(message, dismissCommand))
        true
    }),
    DuelInvite(Regex("(\\[.*] )?(?<player>\\S{1,16}) has invited you to (?<duel>\\S+)!"), FeaturesToggle::duelInvite, action=action@{ _, result ->
        val player = result.groups["player"]?.value ?: return@action false
        val duel = result.groups["duel"]?.value ?: return@action false

        OverlayFeature.setOverlay(DuelInviteOverlay(player, duel))
        true
    }),
    EventRewards(Regex("§e§lCLICK HERE §eto claim your rewards!"), FeaturesToggle::eventRewards, action=action@{ message, _ ->
        findClickCommand(message) { it == "/vieweventrewards" } ?: return@action false

        OverlayFeature.setOverlay(EventRewardsOverlay())
        true
    }),
    FriendRequest(Regex("Friend request from ((?<rank>\\[.+] )?(?<player>\\S{1,16})).*"), FeaturesToggle::friendRequest, action=action@{ _, result ->
        val player = result.groups["player"]?.value ?: return@action false

        OverlayFeature.setOverlay(FriendRequestOverlay(player))
        true
    }),
    GuildInvite(Regex("Click here to accept or type (?<command>/guild accept (?<name>\\w+))!"), FeaturesToggle::guildInvite, action=action@{ message, result ->
        val inviter = result.groups["name"]?.value ?: return@action false

        // Optionally extract guild name from the full message
        val guildName = extractGuildName(message)

        OverlayFeature.setOverlay(GuildRequestOverlay(inviter, guildName))
        true
    }),
    NewObjective(Regex("NEW OBJECTIVE"), FeaturesToggle::newObjective, action=action@{ message, _ ->
        ChatHandler.waitForMessages(1) action@{ messages ->
            val objective = messages.firstOrNull() ?: return@action
            OverlayFeature.setOverlay(NewObjectiveOverlay(message, objective))
        }
        true
    }),
    OptionSelect(Regex("Select an option: "), FeaturesToggle::npcOptionSelection, action=action@{ message, _ ->
        val optionComponent = findComponent(message) { ChatFormatting.stripFormatting(((it as? MutableComponent)?.contents as? PlainTextContents.LiteralContents)?.text)?.trim() == "Select an option:" } ?: return@action false

        // Options are either separate siblings, each with its own click event, or grouped as the
        // children of one (empty) sibling that carries a shared click event.
        val responses = optionComponent.siblings.flatMap { response ->
            val parentEvent = response.style.clickEvent
            if (response.siblings.isNotEmpty() && response.string.trim().isNotEmpty() &&
                ((response as? MutableComponent)?.contents as? PlainTextContents.LiteralContents)?.text.isNullOrEmpty()
            ) {
                response.siblings.map { child -> child to (child.style.clickEvent ?: parentEvent) }
            } else {
                listOf(response to parentEvent)
            }
        }

        if(!responses.all { (it.second as? ClickEvent.Custom)?.id?.equals(dialogueResponseId) == true }) return@action false

        // Drop bracket/arrow-only components (e.g. "[", "] ", " ➜ ") that carry no actual option text
        val options = responses
            .map { (component, clickEvent) ->
                component.string.trim().removePrefix("➜").replace("[", "").replace("]", "").trim() to clickEvent
            }
            .filter { (text, _) -> text.isNotEmpty() }

        val texts = options.map { it.first }
        val clickEvents = options.mapNotNull { it.second as? ClickEvent.Custom }.filter { it.id == dialogueResponseId }

        if(texts.size != clickEvents.size) return@action false

        when(texts.size) {
            1 -> {
                if(ChatFormatting.stripFormatting(texts[0]) == "LEAVE" && isCritterSafariLeave()) {
                    // The user was prompted if they want to leave the Critter Safari
                    OverlayFeature.setOverlay(SingleOptionSelectOverlay(texts[0], clickEvents[0], "Leave the Critter Safari?"))
                } else {
                    OverlayFeature.setOverlay(SingleOptionSelectOverlay(texts[0], clickEvents[0]))
                }
                return@action true
            }

            2 -> {
                if (ChatFormatting.stripFormatting(texts[0]) == "Yes" && ChatFormatting.stripFormatting(texts[1]) == "No" && isHoppityOptionAccept()) {
                    // This is the hoppity call
                    OverlayFeature.setOverlay(
                        TwoOptionsSelectOverlay(
                            texts[0],
                            clickEvents[0],
                            texts[1],
                            clickEvents[1],
                            "Accept Hoppity's Chocolate Rabbit?"
                        )
                    )
                } else {
                    OverlayFeature.setOverlay(TwoOptionsSelectOverlay(texts[0], clickEvents[0], texts[1], clickEvents[1]))
                }
                return@action true
            }

            3 -> {
                OverlayFeature.setOverlay(
                    ThreeOptionsSelectOverlay(
                        texts[0],
                        clickEvents[0],
                        texts[1],
                        clickEvents[1],
                        texts[2],
                        clickEvents[2]
                    )
                )
                return@action true
            }

            4 -> {
                OverlayFeature.setOverlay(
                    FourOptionsSelectOverlay(
                        texts[0],
                        clickEvents[0],
                        texts[1],
                        clickEvents[1],
                        texts[2],
                        clickEvents[2],
                        texts[3],
                        clickEvents[3]
                    )
                )
                return@action true
            }

            5 -> {
                OverlayFeature.setOverlay(
                    FiveOptionsSelectOverlay(
                        texts[0],
                        clickEvents[0],
                        texts[1],
                        clickEvents[1],
                        texts[2],
                        clickEvents[2],
                        texts[3],
                        clickEvents[3],
                        texts[4],
                        clickEvents[4]
                    )
                )
                return@action true
            }
        }
        false
    }),
    PartyCommand(Regex("§9Party §8> §.(\\[.*] )?(?<player>\\w{1,16})§.: !(?<command>\\S+)$"), FeaturesToggle::partyCommands, action=action@{ _, result ->
        val player = result.groups["player"]?.value ?: return@action false
        val command = result.groups["command"]?.value ?: return@action false

        val partyCommand = PartyCommandOverlay.PartyCommand.getCommand(command)

        if(partyCommand == null) {
            logger.sendInfo("[PO] Unknown party command received, ignoring it: $command")
            return@action false
        }

        OverlayFeature.setOverlay(PartyCommandOverlay(player, partyCommand))
        true
    }),
    PartyInvite(Regex("\n(?:\\[.*] )?(?<player>\\S{1,16}) has invited you to join (?:their|(?:\\[.*] ?)?\\w{1,16}'s)? party!"), FeaturesToggle::partyInvites, action=action@{ _, result ->
        val player = result.groups["player"]?.value ?: return@action false

        OverlayFeature.setOverlay(PartyInviteOverlay(player))
        true
    }),
    SafariMilestoneReminder(Regex("§2§lMILESTONES! §aYou have unclaimed §2Safari Milestones§a!"), FeaturesToggle::safariMilestoneReminder, action=action@{ _, _ ->
        OverlayFeature.setOverlay(SafariMilestoneReminderOverlay())
        true
    }),
    SkyblockTrade(Regex("(?<player>\\S{1,16}) (?:§.)?has sent you a trade request"), FeaturesToggle::skyblockTrade, action=action@{ message, result ->
        val player = result.groups["player"]?.value ?: return@action false
        val acceptCommand = findClickCommand(message) { it.startsWith("/tradeaccept") } ?: return@action false

        OverlayFeature.setOverlay(SkyblockTradeOverlay(player, acceptCommand))
        true
    }),
    SphinxResponse(Regex("Click your response to answer!"), FeaturesToggle::sphinxResponse, action=action@{ _, _ ->
        val messages = ChatHandler.getLastMessages(15, false).reversed()
        val (question, answerA, answerB, answerC) = extractSphinxResponse(messages) ?: return@action false

        OverlayFeature.setOverlay(SphinxResponseOverlay(question, answerA, answerB, answerC))
        true
    }),
    StarlynSisterRewards(Regex("Come see me at (?:§2Moonglade Marsh|§6Torrhus Canyon) §for §e§lCLICK HERE§f to claim your rewards!"), FeaturesToggle::starlynSisterRewards, action=action@{ message, _ ->
        findClickCommand(message) { it == "/starlynsisterrewards" } ?: return@action false

        OverlayFeature.setOverlay(StarlynSisterRewardsOverlay())
        true
    }),
    StatDiscovery(Regex("^NEW STAT DISCOVERED! "), FeaturesToggle::statDiscovery, action=action@{ message, _ ->
        ChatHandler.waitForMessages(2) action@{ messages ->
            val statExplanation = messages.lastOrNull() ?: return@action
            OverlayFeature.setOverlay(StatDiscoveryOverlay(message, statExplanation))
        }
        true
    }),
    TimberNotification(Regex("TIMBER! You felled the entire"), FeaturesToggle::timberNotification, action=action@{ message, _ ->
        OverlayFeature.setOverlay(TimberNotificationOverlay(message))
        true
    }),
    TrapperHunt(Regex("Accept the trapper's task to hunt the animal?"), FeaturesToggle::trapperHunt, action=action@{ message, _ ->
        lastTrapperQuest = Clock.System.now()

        val acceptCommand = findClickCommand(message) { it.contains("[YES]") } ?: return@action false
        val denyCommand = findClickCommand(message) { it.contains("[NO]") } ?: return@action false

        OverlayFeature.setOverlay(TrapperHuntOverlay(acceptCommand, denyCommand))
        true
    }),
    TrapperRestart(Regex("^Killing the animal rewarded you \\d+ pelts"), FeaturesToggle::trapperHunt, action=action@{ _, _ ->
        val cooldown = 20.seconds - (Clock.System.now() - (lastTrapperQuest ?: Clock.System.now()))

        ScheduleHandler.scheduler.launch { // TODO only works when having a cookie buff
            delay(cooldown)

            OverlayFeature.setOverlay(TrapperRestartOverlay())
        }
        true
    }),
    TreeGiftMilestone(Regex("§eClick to claim rewards!"), FeaturesToggle::treeGiftMilestone, action=action@{ message, _ ->
        val command = findClickCommand(message) { it.startsWith("/treegifts ") } ?: return@action false

        val treeGiftMessage = ChatHandler.getLastMessages(10).firstOrNull {
            it.string.trim().startsWith("TREE GIFTS MILESTONE")
        } ?: return@action false

        val strippedMessage = MutableComponent.create(treeGiftMessage.contents)
        treeGiftMessage.siblings.filter { it.string.trim() != "TREE GIFTS MILESTONE" }.forEach {
            strippedMessage.append(it)
        }
        strippedMessage.style = treeGiftMessage.style

        OverlayFeature.setOverlay(TreeGiftMilestoneOverlay(strippedMessage, command))
        true
    }),
    TrophyFishGg(Regex("§6§lCLICK HERE §eto say §6gg§e!"), FeaturesToggle::trophyFishGg, action={ _, _ ->
        OverlayFeature.setOverlay(TrophyFishGgOverlay())
        true
    }),
    UmberellaReminder(Regex("^Your Umberella despawned."), FeaturesToggle::umberellaReminder, action={ _, _ ->
        OverlayFeature.setOverlay(UmberellaReminderOverlay())
        true
    });

    companion object {
        private val logger = LoggerFactory.getLogger(ChatRegex::class.java)
        private val formattingByName = ChatFormatting.entries.associateBy {
            sanitizeColorName(it.name)
        }

        val floorPattern = Regex("Floor (I{1,3}|IV|VI{0,2})$")
        val bestiaryMilestoneAmountPattern = Regex("You have (?<amount>\\d+) pending Bestiary Milestones")
        val abiphoneCallerPattern = Regex("✆ (.+) (§e)?✆")
        val hoppityCallPattern = Regex("\\[NPC] Hoppity: ✆ I just got a new Chocolate Rabbit and was wondering if you wanted to buy it\\.")
        val critterSafariLeavePattern = Regex("§fWould you like to leave the §2Critter Safari§f?")
        val guildInvitePattern = Regex("has invited you to join their guild, (.+)!")
        val sphinxAnswerPattern = Regex("^(?:§.)*\\s*(?<label>[ABC])\\)\\s*(?<answer>(?:§.)*.+)$")
        val dialogueResponseId = Identifier.fromNamespaceAndPath("skyblock", "dialogue_response")

        var lastTrapperQuest: Instant? = null

        private data class SphinxResponseData(
            val question: String,
            val answerA: String,
            val answerB: String,
            val answerC: String
        )

        private fun extractSphinxResponse(messages: List<Component>): SphinxResponseData? {
            val rawTexts = messages.map { it.string.trim() }
            val texts = rawTexts.map {
                ChatFormatting.stripFormatting(it).orEmpty().trim()
            }
            val questionMarker = texts.lastIndexOf("Question")
            if (questionMarker == -1) return null

            val question = texts.getOrNull(questionMarker + 1)
                ?.takeIf { it.isNotEmpty() }
                ?: return null

            val answers = rawTexts.drop(questionMarker + 2).mapNotNull { rawText ->
                val match = sphinxAnswerPattern.matchEntire(rawText) ?: return@mapNotNull null
                val label = match.groups["label"]?.value ?: return@mapNotNull null
                val answer = match.groups["answer"]?.value?.trim().orEmpty()
                if (ChatFormatting.stripFormatting(answer).orEmpty().isBlank()) null else label to answer
            }.distinctBy { answer ->
                answer.first to ChatFormatting.stripFormatting(answer.second).orEmpty().trim()
            }

            if (answers.map { it.first } != listOf("A", "B", "C")) return null

            return SphinxResponseData(question, answers[0].second, answers[1].second, answers[2].second)
        }

        private fun findComponent(component: Component, predicate: (Component) -> Boolean): Component? {
            if(predicate(component)) return component

            // Traverse siblings
            for (sibling in component.siblings) {
                val result = findComponent(sibling, predicate)
                if (result != null) return result
            }

            return null
        }

        private fun isHoppityOptionAccept(): Boolean {
            return ChatHandler.findInHistory(10) { message ->
                hoppityCallPattern.containsMatchIn(ChatFormatting.stripFormatting(message) ?: "")
            } != null
        }

        private fun isCritterSafariLeave(): Boolean {
            return ChatHandler.findInHistory(10) { message ->
                critterSafariLeavePattern.containsMatchIn(message)
            } != null
        }

        /**
         * Traverses a Component tree to find a click command that matches the given predicate.
         *
         * @param component The root component to traverse
         * @param predicate A function that tests either the command string or the component's text
         * @return The matching command string, or null if not found
         */
        private fun findClickCommand(component: Component, predicate: (String) -> Boolean): String? {
            val style = component.style
            val clickEvent = style.clickEvent as? ClickEvent.RunCommand

            if (clickEvent != null) {
                val command = clickEvent.command
                val text = component.string

                // Check if either the command or text matches the predicate
                if (predicate(command) || predicate(text)) {
                    return command
                }
            }

            // Traverse siblings
            for (sibling in component.siblings) {
                val result = findClickCommand(sibling, predicate)
                if (result != null) return result
            }

            return null
        }

        /**
         * Extracts the guild name from a guild invite message.
         * Looks for the pattern "has invited you to join their guild, <guildName>!"
         *
         * @param message The full message component
         * @return The guild name, or null if not found
         */
        private fun extractGuildName(message: Component): String? {
            val fullText = message.string
            val match = guildInvitePattern.find(fullText)
            return match?.groups?.get(1)?.value
        }

        /**
         * Extracts the type (MM or Catacombs) and floor from a catacombs requeue message.
         * Parses the hover event to find "MM The Catacombs" or "The Catacombs" and "Floor I" through "Floor VII"
         *
         * @param message The full message component
         * @return A pair of (type, floor), or null if not found
         */
        private fun extractCatacombsInfo(message: Component): Pair<String, String>? {
            val hoverText = extractHoverText(message)
            if (hoverText != null) {
                // Extract type (MM or Catacombs)
                val type = if (hoverText.contains("MM The Catacombs")) {
                    "MM"
                } else if (hoverText.contains("The Catacombs")) {
                    "Catacombs"
                } else {
                    return null
                }

                // Extract floor (Floor I through Floor VII)
                val floorMatch = floorPattern.find(hoverText)
                val floor = floorMatch?.value ?: return null

                return Pair(type, floor)
            }
            return null
        }

        /**
         * Recursively extracts hover text from a component tree.
         *
         * @param component The root component to traverse
         * @return The concatenated hover text, or null if not found
         */
        private fun extractHoverText(component: Component): String? {
            val style = component.style
            val hoverEvent = style.hoverEvent as? HoverEvent.ShowText

            if (hoverEvent != null) {
                return ChatFormatting.stripFormatting(hoverEvent.value.string)
            }

            // Traverse siblings
            for (sibling in component.siblings) {
                val result = extractHoverText(sibling)
                if (result != null) return result
            }

            return null
        }

        /**
         * Extracts the caller name from recent Abiphone call messages.
         * Searches the last 5 messages for the pattern "§e✆ Fann ✆ §7" or "§e✆ §dSuus §e✆"
         *
         * @return The caller's name, or null if not found
         */
        private fun extractAbiphoneCaller(): Component? {
            val recentMessage = ChatHandler.findInHistory(25) { message ->
                abiphoneCallerPattern.containsMatchIn(message)
            } ?: return null

            val siblings = recentMessage.siblings.filter { it.siblings.isEmpty() }

            val callerName = siblings.firstOrNull { it.string.replace("✆", "").isNotBlank() }

            return callerName?.let {
                Component.literal(it.string.replace("✆", "").trim()).withStyle(callerName.style)
            } ?: recentMessage.let { msg ->
                abiphoneCallerPattern.find(msg.string)?.groups?.get(1)?.value?.let(Component::literal)
            }
        }

        private fun formatMessageWithColor(component: Component): String {
            val color = component.style.color?.serialize()
            val legacyFormatting = getByName(color)

            return (legacyFormatting?.toString() ?: "") + component.string
        }

        private fun sanitizeColorName(color: String): String {
            return color.lowercase().replace("[^a-z]".toRegex(), "")
        }

        private fun getByName(color: String?): ChatFormatting? {
            if(color == null) return null

            val sanitized = sanitizeColorName(color)

            return formattingByName[sanitized]
        }
    }
}