package com.cohere.flow

import com.cohere.flow.flowengine.AppStyleRule
import com.cohere.flow.flowengine.AutoEditEngine
import com.cohere.flow.flowengine.CommandAction
import com.cohere.flow.flowengine.CommandModeEngine
import com.cohere.flow.flowengine.ContextStyleEngine
import com.cohere.flow.flowengine.DictionaryRule
import com.cohere.flow.flowengine.FlowPostProcessor
import com.cohere.flow.flowengine.PersonalDictionaryEngine
import com.cohere.flow.flowengine.PostProcessInput
import com.cohere.flow.flowengine.SnippetEngine
import com.cohere.flow.flowengine.VoiceSnippet
import com.cohere.flow.flowengine.WritingStyle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowIntelligenceTest {

    @Test
    fun autoEditRemovesFillersStuttersAndResolvesBacktracking() {
        val engine = AutoEditEngine()
        assertEquals(
            "Let's meet at 3 tomorrow.",
            engine.process("um let's meet at 2, actually 3 tomorrow.")
        )
        assertEquals(
            "Send it to Jessica.",
            engine.process("uh send it to Sarah, no wait, Jessica.")
        )
        assertEquals(
            "I think this works great.",
            engine.process("I I think this works great.")
        )
        assertEquals(
            "We should ship Friday.",
            engine.process("We should ship Monday. Scratch that. We should ship Friday.")
        )
    }

    @Test
    fun autoEditFormatsSpokenListsAndParagraphs() {
        val engine = AutoEditEngine()
        val bullets = engine.process("Shopping list bullet point coffee bullet point oat milk bullet point eggs")
        assertTrue(bullets.contains("- Coffee"))
        assertTrue(bullets.contains("- Oat milk"))
        assertTrue(bullets.contains("- Eggs"))

        val numbered = engine.process("Plan first download nano, second enable overlay, third bind side button")
        assertTrue(numbered.contains("1. Download nano"))
        assertTrue(numbered.contains("2. Enable overlay"))
        assertTrue(numbered.contains("3. Bind side button"))

        val paras = engine.process("Hello team new paragraph Let's review the release.")
        assertTrue(paras.contains("\n\n"))
    }

    @Test
    fun personalDictionaryReplacesCustomJargonAndDetectsAutoLearn() {
        val dict = PersonalDictionaryEngine()
        val rules = listOf(
            DictionaryRule(spokenForm = "cube control", replacement = "kubectl"),
            DictionaryRule(spokenForm = "cohere flow", replacement = "Cohere Flow")
        )
        val out = dict.apply("Run cube control from cohere flow now.", rules)
        assertEquals("Run kubectl from Cohere Flow now.", out)

        val candidate = dict.detectAutoLearnCandidate("Send to Anes today", "Send to Anesu today")
        assertNotNull(candidate)
        assertEquals("Anes", candidate!!.first)
        assertEquals("Anesu", candidate.second)
    }

    @Test
    fun snippetEngineExpandsVoiceTriggersAndVariables() {
        val engine = SnippetEngine()
        val snippets = listOf(
            VoiceSnippet(1, "my calendar link", "https://cal.com/anesu"),
            VoiceSnippet(2, "paste clip", "Copied: {clipboard}")
        )
        val (expanded, matched) = engine.expand("insert my calendar link.", snippets)
        assertEquals("https://cal.com/anesu", expanded)
        assertEquals(1L, matched?.id)

        val (inlineExpanded, _) = engine.expand("Here is paste clip for review", snippets, clipboardText = "PR #42")
        assertEquals("Here is Copied: PR #42 for review", inlineExpanded)
    }

    @Test
    fun contextStyleAdaptsToActiveApp() = runTest {
        val styleEngine = ContextStyleEngine()
        val (waStyle, _) = styleEngine.resolveStyle("com.whatsapp", WritingStyle.AUTO, emptyList())
        assertEquals(WritingStyle.CASUAL, waStyle)

        val (gmStyle, _) = styleEngine.resolveStyle("com.google.android.gm", WritingStyle.AUTO, emptyList())
        assertEquals(WritingStyle.PROFESSIONAL, gmStyle)

        val (termuxStyle, _) = styleEngine.resolveStyle("com.termux", WritingStyle.AUTO, emptyList())
        assertEquals(WritingStyle.CODE, termuxStyle)

        assertEquals("On my way", styleEngine.applyStyle("On my way.", WritingStyle.CASUAL))
        assertEquals("Let's deploy.", styleEngine.applyStyle("I just wanted to say that basically let's deploy.", WritingStyle.CONCISE))
        assertEquals("user_id == 42", styleEngine.applyStyle("user underscore id double equals 42", WritingStyle.CODE))
    }

    @Test
    fun commandModeHandlesOfflineVoiceEdits() = runTest {
        val cmd = CommandModeEngine()

        val upper = cmd.execute("make it uppercase", "hello world")
        assertTrue(upper is CommandAction.ReplaceText && upper.newText == "HELLO WORLD")

        val bullets = cmd.execute("turn into bullet points", "Ship APK. Test side button. Celebrate.")
        assertTrue(bullets is CommandAction.ReplaceText && bullets.newText.contains("- Ship APK."))

        val delLast = cmd.execute("delete last sentence", "First sentence. Second sentence.")
        assertTrue(delLast is CommandAction.ReplaceText && delLast.newText == "First sentence.")

        assertEquals(CommandAction.UndoLastDictation, cmd.execute("undo last", "anything"))
        assertEquals(CommandAction.ClearField, cmd.execute("clear all", "anything"))
    }

    @Test
    fun fullPostProcessorChainWorksEndToEnd() = runTest {
        val processor = FlowPostProcessor()
        val res = processor.process(
            PostProcessInput(
                rawTranscript = "um I just wanted to say that we should run cube control at 2, actually 3",
                activePackageName = "com.Slack",
                dictionaryRules = listOf(DictionaryRule(spokenForm = "cube control", replacement = "kubectl")),
                appStyleRules = listOf(AppStyleRule("com.Slack", "Slack", WritingStyle.CONCISE))
            )
        )
        assertEquals(WritingStyle.CONCISE, res.appliedStyle)
        assertEquals("We should run kubectl at 3", res.finalText)
    }
}
