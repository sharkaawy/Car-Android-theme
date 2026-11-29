package com.sharkaawy.carlauncher.data

/**
 * The online licence server (see server/README.md). [SERVER_PUBLIC_KEY] is the public half of the SERVER's own signing key (not the owner's):
 * the unit only believes replies signed with it. Left empty, the unit never goes online for its licence and everything works as before.
 */
const val SERVER_PUBLIC_KEY = ""
const val ONLINE_BASE_URL = "https://api.carlink.workers.dev"
