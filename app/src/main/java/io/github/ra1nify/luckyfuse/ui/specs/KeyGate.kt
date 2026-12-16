package io.github.ra1nify.luckyfuse.ui.specs

/** Page-level key lock; UI-only. */
class KeyGate(val passphrase: String) {

    init {
        // An empty passphrase would make contains("") always true; reject it.
        require(passphrase.isNotEmpty()) { "KeyGate passphrase must not be empty" }
    }
}
