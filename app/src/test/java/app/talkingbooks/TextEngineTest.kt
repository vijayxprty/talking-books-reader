package app.talkingbooks

import org.junit.Assert.*
import org.junit.Test

class TextEngineTest {

    @Test fun hindiSentencesSplitOnDanda() {
        val s = TextEngine.splitSentences("राम घर गया। सीता भी आई। फिर दोनों ने खाना खाया।")
        assertEquals(3, s.size)
        assertEquals("राम घर गया।", s[0])
    }

    @Test fun englishSentencesKeepDecimalsAndAbbreviations() {
        val s = TextEngine.splitSentences("The price is 3.5 rupees. Dr. Sharma agreed. Really?")
        assertEquals(3, s.size)
        assertTrue(s[0].contains("3.5"))
    }

    @Test fun paragraphsAndWhitespaceNormalised() {
        val s = TextEngine.splitSentences("First line\nstill first.\n\n  Second   para here.")
        assertEquals(2, s.size)
        assertEquals("First line still first.", s[0])
    }

    @Test fun bm25FindsHindiAnswerWithPage() {
        val book = listOf(
            Sentence(1, "गाँव में एक पुराना बरगद का पेड़ था।"),
            Sentence(2, "राम ने बरगद के नीचे बैठकर किताब पढ़ी।"),
            Sentence(3, "शाम को बारिश शुरू हो गई और सब घर लौट गए।")
        )
        val answer = TextEngine.answer(book, "राम ने किताब कहाँ पढ़ी?", Lang.HINDI)
        assertNotNull(answer)
        assertTrue(answer!!.contains("पेज 2"))
        assertTrue(answer.contains("बरगद"))
    }

    @Test fun bm25FindsEnglishAnswerWithPage() {
        val book = listOf(
            Sentence(1, "The lighthouse stood on the rocky shore."),
            Sentence(5, "Captain Meera steered the ship through the storm safely."),
            Sentence(9, "The harbour lights came on at dusk.")
        )
        val answer = TextEngine.answer(book, "Who steered the ship through the storm?", Lang.ENGLISH)
        assertNotNull(answer)
        assertTrue(answer!!.contains("page 5"))
        assertTrue(answer.contains("Meera"))
    }

    @Test fun unknownQuestionReturnsNull() {
        val book = listOf(Sentence(1, "Cats sleep all day."))
        assertNull(TextEngine.answer(book, "What is quantum chromodynamics?", Lang.ENGLISH))
    }

    @Test fun commandsEnglish() {
        assertEquals(
            TextEngine.Command.ReadPage(12),
            TextEngine.parseCommand("read page 12")
        )
        assertEquals(TextEngine.Command.Pause, TextEngine.parseCommand("pause"))
        assertEquals(TextEngine.Command.Resume, TextEngine.parseCommand("continue reading"))
        assertEquals(
            TextEngine.Command.ReadFromBeginning,
            TextEngine.parseCommand("start from beginning")
        )
        assertEquals(TextEngine.Command.NextPage, TextEngine.parseCommand("next page"))
    }

    @Test fun commandsHindi() {
        assertEquals(
            TextEngine.Command.ReadPage(7),
            TextEngine.parseCommand("पेज ७ पढ़ो")
        )
        assertEquals(TextEngine.Command.Pause, TextEngine.parseCommand("रुको"))
        assertEquals(TextEngine.Command.Resume, TextEngine.parseCommand("आगे पढ़ो"))
        assertEquals(
            TextEngine.Command.ReadFromBeginning,
            TextEngine.parseCommand("शुरू से पढ़ो")
        )
        assertEquals(
            TextEngine.Command.SummarizePage,
            TextEngine.parseCommand("इस पेज का सार बताओ")
        )
        assertEquals(TextEngine.Command.ReadBook, TextEngine.parseCommand("किताब पढ़ो"))
    }

    @Test fun questionIsNotACommand() {
        val cmd = TextEngine.parseCommand("राम ने किताब कहाँ पढ़ी?")
        assertTrue(cmd is TextEngine.Command.Question)
    }

    @Test fun summaryPicksTopSentencesInOrder() {
        val page = listOf(
            Sentence(1, "The river flows through the valley."),
            Sentence(1, "Birds sing in the morning."),
            Sentence(1, "The river valley is green and wide."),
            Sentence(1, "People farm beside the river.")
        )
        val summary = TextEngine.summarize(page, maxSentences = 2)
        assertTrue(summary.contains("river"))
    }
}
