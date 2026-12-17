package com.example.core

/**
 * Rust-inspired algebraic Result type (`Outcome<T, E>`) enforcing explicit error handling
 * without unchecked exception propagation across domain boundaries.
 */
sealed interface Outcome<out T, out E> {
  data class Ok<out T>(val value: T) : Outcome<T, Nothing>
  data class Err<out E>(val error: E) : Outcome<Nothing, E>

  val isOk: Boolean get() = this is Ok
  val isErr: Boolean get() = this is Err

  fun getOrNull(): T? = when (this) {
    is Ok -> value
    is Err -> null
  }

  fun errorOrNull(): E? = when (this) {
    is Ok -> null
    is Err -> error
  }
}

inline fun <T, E, R> Outcome<T, E>.map(transform: (T) -> R): Outcome<R, E> = when (this) {
  is Outcome.Ok -> Outcome.Ok(transform(value))
  is Outcome.Err -> this
}

inline fun <T, E, R> Outcome<T, E>.fold(onOk: (T) -> R, onErr: (E) -> R): R = when (this) {
  is Outcome.Ok -> onOk(value)
  is Outcome.Err -> onErr(error)
}

sealed interface SystemError {
  val message: String

  data class PermissionDenied(override val message: String) : SystemError
  data class TelemetryUnavailable(override val message: String) : SystemError
  data class CloudSyncFailed(override val message: String, val code: String? = null) : SystemError
  data class ValidationFailed(override val message: String) : SystemError
  data class IoFailed(override val message: String) : SystemError
}
