package org.pocketpad.app.session

/** Result of creating an invitation. */
sealed interface InviteResult {
    class Created(val text: String, val minutes: Long) : InviteResult
    data object NeedReachable : InviteResult
    data object BadName : InviteResult
    data object TooMany : InviteResult
    data object Locked : InviteResult
}

/** Result of adding someone with an invitation. */
sealed interface AddResult {
    data object Added : AddResult
    data object InvalidInvite : AddResult
    data object BadName : AddResult
    data object NeedTor : AddResult
    data object NeedReachable : AddResult
    data object AlreadyContact : AddResult
    data object NoAnswer : AddResult
    data object Failed : AddResult
    data object Locked : AddResult
    data object StorageError : AddResult
}

/** Result of checking whether a contact is reachable. */
sealed interface CheckResult {
    data object Reachable : CheckResult
    data object NoAnswer : CheckResult
    data object Failed : CheckResult
    data object NeedTor : CheckResult
    data object NeedReachable : CheckResult
    data object NoKey : CheckResult
    data object Locked : CheckResult
}
