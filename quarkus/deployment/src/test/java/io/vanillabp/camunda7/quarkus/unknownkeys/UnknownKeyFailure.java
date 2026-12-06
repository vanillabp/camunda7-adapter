package io.vanillabp.camunda7.quarkus.unknownkeys;

/**
 * What a boot which refused said, as one string: the messages of the whole chain of causes.
 */
final class UnknownKeyFailure {

  private UnknownKeyFailure() {
  }

  /**
   * @param throwable What the boot threw
   * @return The messages of the whole chain, one per line
   */
  static String messagesOf(
      final Throwable throwable) {

    final var messages = new StringBuilder();
    var cause = throwable;
    while (cause != null) {
      messages
          .append(cause.getMessage())
          .append('\n');
      for (final var suppressed : cause.getSuppressed()) {
        messages
            .append(suppressed.getMessage())
            .append('\n');
      }
      cause = cause.getCause() == cause
          ? null
          : cause.getCause();
    }
    return messages.toString();

  }

}
