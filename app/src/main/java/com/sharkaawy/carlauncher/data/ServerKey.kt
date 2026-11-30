package com.sharkaawy.carlauncher.data

/**
 * The online licence server (see server/README.md). [SERVER_PUBLIC_KEY] is the public half of the SERVER's own signing key (not the owner's):
 * the unit only believes replies signed with it. Left empty, the unit never goes online for its licence and everything works as before.
 */
const val SERVER_PUBLIC_KEY =
    "3059301306072a8648ce3d020106082a8648ce3d03010703420004574cd20db81d347164fb9e800a3c2f1a38de13578e560a21429aa44d1cc92e345a0452dba676bb586a847179d7e599423ea849895d7a2c0d64bcc44c640aa1cc"
const val ONLINE_BASE_URL = "https://api.carlink.workers.dev"
