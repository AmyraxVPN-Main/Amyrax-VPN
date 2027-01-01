package com.amyrax.app.ui

/**
 * Arrow keys follow the picture by themselves: each goes to the nearest thing in its direction, in every layout and
 * language. Only two things need a word: when a ring shows where the focus is, and what "OK" does when it is nowhere.
 */
internal object RemoteNavigation {
    fun showsRing(focused: Boolean, keyboardInput: Boolean): Boolean = focused && keyboardInput

    /** "OK" on a remote with nothing chosen yet goes to the connect button instead of pressing something unseen. */
    fun goesToConnect(somethingChosen: Boolean, keyboardInput: Boolean): Boolean = !(somethingChosen && keyboardInput)
}
