package io.vanillabp.camunda7.quarkus.javatime;

import java.time.LocalDate;
import java.util.Optional;

/**
 * A value of the application's own, as its code might store it in an object variable.
 *
 * @param dueDate A date, which needs the module JSR310
 * @param dueLater An optional, which needs the module Jdk8
 */
public record OwnSchedule(LocalDate dueDate, Optional<LocalDate> dueLater) {
}
