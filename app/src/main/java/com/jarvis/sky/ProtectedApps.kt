package com.jarvis.sky

object ProtectedApps {
    private val protectedPackages = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp"
    )

    // Unknown package state is treated as protected (fail closed).
    fun isProtected(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return true
        val p = packageName.lowercase()
        return p in protectedPackages ||
            p.contains("upi") || p.contains("payment") || p.contains("bank")
    }
}
