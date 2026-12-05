// Stand-in for com.google.android.gms:play-services-base (see README.md). Not part of the app.
package com.google.android.gms.common.api

import android.app.Activity

open class ApiException(val statusCode: Int) : Exception()

open class ResolvableApiException(statusCode: Int) : ApiException(statusCode) {
    @Throws(android.content.IntentSender.SendIntentException::class)
    fun startResolutionForResult(activity: Activity, requestCode: Int) {}
}
