package com.flowpilot.app.ui.screens

import android.content.Context
import android.content.res.Configuration
import org.robolectric.RuntimeEnvironment
import com.flowpilot.app.data.model.ConditionCombinator
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionNode.Group
import com.flowpilot.app.data.model.ConditionNode.Leaf
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.RuleCondition
import com.google.common.truth.Truth.assertThat
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ConditionTreeTest {
    private val wifi = Leaf(RuleCondition(ConditionType.WIFI_DISABLED))
    private val saver = Leaf(RuleCondition(ConditionType.BATTERY_SAVER_ON))
    private val screen = Leaf(RuleCondition(ConditionType.SCREEN_ON))
    private fun or(vararg nodes: ConditionNode) = Group(ConditionCombinator.OR, children = nodes.toList())
    private fun and(vararg nodes: ConditionNode) = Group(children = nodes.toList())

    private fun sentence(language: String, node: ConditionNode, nested: Boolean = false): String {
        val app: Context = RuntimeEnvironment.getApplication()
        val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        val context = app.createConfigurationContext(config)
        return conditionSentence(node, sentenceWords(context), { conditionText(context, it) }, nested)
    }

    @Test fun sentenceReadsAndOrNotAndNestedGroups() {
        assertThat(sentence("en", or(wifi, saver))).isEqualTo("Wi-Fi is off or Battery saver is on")
        assertThat(sentence("en", and(screen, or(wifi, saver))))
            .isEqualTo("Screen is on and (Wi-Fi is off or Battery saver is on)")
        assertThat(sentence("en", and(toggleNot(screen), toggleNot(or(wifi, saver)))))
            .isEqualTo("Not Screen is on and Not (Wi-Fi is off or Battery saver is on)")
    }

    @Test fun sentenceInTurkish() {
        val words = sentence("tr", and(screen, toggleNot(or(wifi, saver))))
        val screenText = sentence("tr", screen)
        val inner = "${sentence("tr", wifi)} veya ${sentence("tr", saver)}"
        assertThat(words).isEqualTo("$screenText ve Değil ($inner)")
        assertThat(screenText).isNotEqualTo(sentence("en", screen))
    }

    @Test fun sentenceKeepsTheSetting() {
        val time = Leaf(RuleCondition(ConditionType.TIME_BETWEEN, startMinute = 60, endMinute = 125))
        assertThat(sentence("en", time)).endsWith(": 01:00–02:05")
    }

    @Test fun editingTwoLevelsDeepLeavesSiblingsUntouched() {
        val deep = or(wifi, saver)
        val middle = and(screen, deep)
        val root = and(screen, middle, toggleNot(saver))
        val edited = updateGroupAt(root, listOf(1, 1)) { it.copy(children = it.children + screen) } as Group
        assertThat(groupAt(edited, listOf(1, 1))).isEqualTo(or(wifi, saver, screen))
        assertThat(edited.children[0]).isSameInstanceAs(root.children[0])
        assertThat((edited.children[1] as Group).children[0]).isSameInstanceAs(screen)
        assertThat(edited.children[2]).isSameInstanceAs(root.children[2])
        assertThat(removeAtPath(edited, listOf(1, 1))).isEqualTo(and(screen, and(screen), toggleNot(saver)))
    }

    @Test fun negatedRootStaysOneCardAndIsNeverFlattened() {
        val root = toggleNot(or(wifi, saver))
        assertThat(root.listItems()).containsExactly(root)
        assertThat(withListItems(root, root.listItems() + screen)).isEqualTo(and(root, screen))
        assertThat(withListItems(root, root.listItems())).isEqualTo(root)
        assertThat(groupAt(root, listOf(0))).isEqualTo(root)
    }

    @Test fun andOrSwitchesTheWholeGroup() {
        val root = and(wifi, saver, screen)
        assertThat(withListItems(root, root.listItems(), ConditionCombinator.OR)).isEqualTo(or(wifi, saver, screen))
    }

    @Test fun notIsAddedAndRemovedWithoutLeavingWrappers() {
        assertThat(toggleNot(toggleNot(wifi))).isEqualTo(wifi)
        assertThat(toggleNot(wifi).asConditionCard()).isEqualTo(wifi.condition to true)
        assertThat(and(wifi).asConditionCard()).isNull()
    }

    @Test fun storedShapeIsKeptUnlessATreeIsNeeded() {
        val flat = listOf(wifi.condition, saver.condition)
        assertThat(storedConditions(null, conditionRoot(flat, null))).isEqualTo(flat to null)
        assertThat(storedConditions(null, or(wifi, saver))).isEqualTo(flat to or(wifi, saver))
        val tree = and(wifi, saver)
        assertThat(storedConditions(tree, conditionRoot(flat, tree))).isEqualTo(flat to tree)
    }
}
