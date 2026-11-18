package com.sharkaawy.carlauncher.data

/**
 * The public half of the owner's licence key (see [com.sharkaawy.carlauncher.shared.License]), as hex. It is made in the phone app
 * (Licenses tab → Create owner key → Share public key) and pasted here before building.
 * Left empty, nothing is locked: the theme is always on. Once it is filled in, the theme only stays on for units the owner activated.
 */
const val OWNER_PUBLIC_KEY =
    "3059301306072a8648ce3d020106082a8648ce3d03010703420004d770a98a3e270ff18fe0c08a9914eb83532b46b3a663a22a17cc45f20b7df060f55c7a2e4055ce9b170576099eca4af4a33e48dd46001076bcae28a92d7795ef"
