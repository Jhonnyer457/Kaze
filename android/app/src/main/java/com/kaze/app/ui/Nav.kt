package com.kaze.app.ui

import androidx.compose.runtime.*
import com.kaze.app.data.Settings
import com.kaze.app.data.Side
import com.kaze.app.engine.Card
import com.kaze.app.play.Play

/** A place in the app. Tabs are the roots, everything else opens on top. */
sealed interface Spot {
    // YouTube
    data object TubeHome : Spot
    data object Shorts : Spot
    data object Subscriptions : Spot
    data object TubeYou : Spot
    data class TubeFound(val query: String) : Spot
    data class Channel(val id: String, val name: String) : Spot
    /** [id] without VL: a playlist id, WL for watch later, LL for liked. FEhistory opens history. */
    data class VideoList(val id: String, val name: String) : Spot
    // Music
    data object MusicHome : Spot
    data object MusicExplore : Spot
    data object MusicLibrary : Spot
    data class MusicFound(val query: String) : Spot
    data class Mix(val card: Card) : Spot
    data object LikedSongs : Spot
    // Both
    data object Search : Spot
    data object SettingsPage : Spot
    /** Videos on one side, songs on the other. */
    data object Downloads : Spot
    /** A downloaded playlist of the side that is open. */
    data class SavedList(val id: String) : Spot
    data object SignIn : Spot
}

object Nav {
    /** False hides the Shorts page until it is finished; a Short then opens like any video. */
    const val SHORTS = true
    val tubeTabs = if (SHORTS) listOf(Spot.TubeHome, Spot.Shorts, Spot.Subscriptions, Spot.Downloads) else listOf(Spot.TubeHome, Spot.Subscriptions, Spot.Downloads)
    val musicTabs = listOf(Spot.MusicHome, Spot.MusicExplore, Spot.MusicLibrary, Spot.Downloads)

    var side by mutableStateOf(Side.Tube); private set
    /** The side the app is going to; the same as [side] once the blood covers the screen. */
    var heading by mutableStateOf(Side.Tube); private set
    /** True while the watch page or the disc page covers the app; false leaves the mini player. */
    var playerOpen by mutableStateOf(false)
    /** Counts switches of side, so the crossing plays once for each. */
    var crossings by mutableIntStateOf(0); private set
    /** Goes up when the tab already open is pressed again: scroll its list to the top. */
    var toTop by mutableIntStateOf(0); private set

    private val stacks = mutableStateMapOf(Side.Tube to listOf<Spot>(Spot.TubeHome), Side.Music to listOf<Spot>(Spot.MusicHome))
    val stack: List<Spot> get() = stacks.getValue(side)
    val open: Set<Pair<Side, Spot>> get() = stacks.flatMap { (side, all) -> all.map { side to it } }.toSet()
    val here: Spot get() = stack.last()
    val tab: Spot get() = stack.first()
    /** The pages on the bar of the side that is open. */
    val tabs: List<Spot> get() = if (side == Side.Tube) tubeTabs else musicTabs

    fun start() { side = if (Settings.startOnMusic.value) Side.Music else Side.Tube; heading = side }
    fun go(spot: Spot) { if (here != spot) stacks[side] = stack + spot; playerOpen = false }
    /** Replaces the page on top, e.g. the search page by its results. */
    fun instead(spot: Spot) { stacks[side] = stack.dropLast(1).ifEmpty { listOf(tab) }.let { if (stack.size == 1) listOf(tab, spot) else it + spot } }
    fun open(tab: Spot) { if (stack == listOf(tab)) toTop++ else stacks[side] = listOf(tab); playerOpen = false }
    /** The page [by] places along the bar, when no other page is on top of it. */
    fun beside(by: Int) { if (stack.size == 1) tabs.getOrNull(tabs.indexOf(tab) + by)?.let { open(it) } }
    fun back(): Boolean {
        if (playerOpen) { playerOpen = false; return true }
        if (stack.size > 1) { stacks[side] = stack.dropLast(1); return true }
        val home = if (side == Side.Tube) Spot.TubeHome else Spot.MusicHome
        if (tab != home) { stacks[side] = listOf(home); return true }
        return false
    }
    fun cross() {
        if (heading != side) return
        heading = if (side == Side.Tube) Side.Music else Side.Tube
        crossings++
    }
    /** Called by the crossing once the screen is covered. */
    fun arrive() {
        if (heading == side) return
        playerOpen = false
        side = heading
        Play.swap(side)
    }
}
