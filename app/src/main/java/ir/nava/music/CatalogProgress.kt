package ir.nava.music

// The new-install mode uses iTunes only; the optional combined mode remains
// available in Settings. Saved enabled/persian choices are never overwritten.
internal enum class CatalogMode(val title: String) {
    APPLE("فقط اپل"), COMBINED("ترکیبی"), OFF("خاموش");
    companion object {
        fun saved(enabled: Boolean? = null, persian: Boolean = false) = when {
            enabled == false -> OFF
            enabled == true && persian -> COMBINED
            else -> APPLE
        }
    }
}

enum class LookupState(val label: String) {
    FOUND("دریافت شد"), INDEX("فهرست فارسی"), ARTIST("سبک هنرمند"), BOTH("فارسی + هنرمند"), SEARCHING("در جست‌وجو"), WAITING("در صف"), MISS("بی‌نتیجه"),
    SHORT("خارج از بازه"), ERROR("خطای اتصال"), OFF("متوقف"), INVALID("بدون نام")
}

// Completed searches include confirmed misses, but failed connections do not
// count as complete. Ineligible/disabled tracks do not enter the denominator.
internal data class CatalogProgress(val total: Int, val checked: Int, val errors: Int,
    val searching: Int, val waiting: Int) {
    val percent: Int get() = if (total == 0) 0 else (checked * 100L / total).toInt()
    val complete: Boolean get() = total > 0 && checked == total
    val needsRetry: Boolean get() = errors > 0 && searching == 0 && waiting == 0
    companion object {
        fun from(totals: Map<LookupState, Int>): CatalogProgress {
            fun n(state: LookupState) = totals[state] ?: 0
            val checked = n(LookupState.FOUND) + n(LookupState.BOTH) +
                n(LookupState.INDEX) + n(LookupState.ARTIST) + n(LookupState.MISS)
            val errors = n(LookupState.ERROR)
            val searching = n(LookupState.SEARCHING)
            val waiting = n(LookupState.WAITING)
            return CatalogProgress(checked + errors + searching + waiting, checked,
                errors, searching, waiting)
        }
    }
}
