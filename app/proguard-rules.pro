# Nothing app-specific is needed: the manifest-declared classes are kept automatically and the
# AndroidX / Compose libraries ship their own consumer rules.
# (BluetoothTransport reflects on a *framework* method, which R8 never renames.)

# The words editor lists strings by name at run time (see CarCore.stringNames); keep the string ids' class as well.
-keep class com.sharkaawy.carlauncher.R$string { *; }
