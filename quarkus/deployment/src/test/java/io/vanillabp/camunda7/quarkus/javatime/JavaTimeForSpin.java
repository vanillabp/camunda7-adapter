package io.vanillabp.camunda7.quarkus.javatime;

import org.camunda.spin.impl.json.jackson.format.JacksonJsonDataFormat;
import org.camunda.spin.spi.DataFormatConfigurator;

import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * What <code>UPGRADE.md</code> tells an application to write when its own code stores
 * <code>java.time</code> or <code>Optional</code> objects as SPIN JSON variables. SPIN finds
 * it through <code>META-INF/services</code>. On Quarkus, that needs
 * {@link SpinWithTheApplicationsClassLoader} instead of the plain plugin.
 */
public class JavaTimeForSpin implements DataFormatConfigurator<JacksonJsonDataFormat> {

  @Override
  public Class<JacksonJsonDataFormat> getDataFormatClass() {

    return JacksonJsonDataFormat.class;

  }

  @Override
  public void configure(
      final JacksonJsonDataFormat dataFormat) {

    dataFormat
        .getObjectMapper()
        .registerModule(new JavaTimeModule())
        .registerModule(new Jdk8Module());

  }

}
