package io.github.ra1nify.luckyfuse.ui.specs

/** Page-level key lock; UI-only. */
class KeyGate(val passphrase: String) {

    init {
        // Reject an empty passphrase.
        require(passphrase.isNotEmpty()) { "KeyGate passphrase must not be empty" }
    }
}
