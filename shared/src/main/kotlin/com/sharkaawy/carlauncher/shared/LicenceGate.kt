package com.sharkaawy.carlauncher.shared

/**
 * Which customer features the phone app opens. The paired screen is "licensed" when it last said it is activated (also during the grace days),
 * in its trial, or built without an owner key; an active licence on the customer's account counts too (it is sent to the screen by itself).
 * Nothing known yet (never paired, no account licence) = not licensed.
 */
object LicenceGate {
    fun allowed(lastUnitStatus: String?, accountHasActive: Boolean, ownerApp: Boolean): Boolean =
        ownerApp || accountHasActive || lastUnitStatus in setOf(DeviceStatus.LICENSED, DeviceStatus.TRIAL, DeviceStatus.OPEN)
}
