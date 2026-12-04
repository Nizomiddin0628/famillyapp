// Stand-in for com.google.android.gms:play-services-tasks (see README.md). Not part of the app.
package com.google.android.gms.tasks

fun interface OnSuccessListener<T> {
    fun onSuccess(result: T)
}

fun interface OnFailureListener {
    fun onFailure(e: Exception)
}

fun interface OnCompleteListener<T> {
    fun onComplete(task: Task<T>)
}

abstract class Task<T> {
    abstract val isSuccessful: Boolean
    abstract val result: T?
    abstract fun addOnSuccessListener(listener: OnSuccessListener<in T>): Task<T>
    abstract fun addOnFailureListener(listener: OnFailureListener): Task<T>
    abstract fun addOnCompleteListener(listener: OnCompleteListener<T>): Task<T>
}
