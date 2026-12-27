package page.poli.sdk.spring;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Optional;
import page.poli.sdk.model.DocumentDescriptor;

/**
 * Jackson module that writes {@link DocumentDescriptor#deleteAfter()} as the API writes its
 * timestamps, in UTC with milliseconds ({@code 2026-10-06T09:45:22.000Z}), so it reads like the
 * descriptor's {@code createdAt} and {@code expiresAt}. The SDK alone drops zero milliseconds. An
 * empty value is written {@code null}, or left out when the application's inclusion setting
 * excludes absent values.
 *
 * <p>Spring Boot adds every {@link com.fasterxml.jackson.databind.Module} bean to its {@code
 * ObjectMapper}; {@link PoliPageAutoConfiguration} registers this one.
 */
public class PoliPageDocumentModule extends SimpleModule {

  private static final long serialVersionUID = 1L;

  /** Creates the module. */
  public PoliPageDocumentModule() {
    super(PoliPageDocumentModule.class.getName());
    setMixInAnnotation(DocumentDescriptor.class, Descriptor.class);
  }

  private abstract static class Descriptor {
    @JsonSerialize(using = MillisecondSerializer.class)
    abstract Optional<Instant> deleteAfter();
  }

  private static final class MillisecondSerializer extends StdSerializer<Optional<Instant>> {

    private static final long serialVersionUID = 1L;

    private static final DateTimeFormatter MILLISECONDS =
        new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

    MillisecondSerializer() {
      super(Optional.class, false);
    }

    // Jackson asks this before writing the property when the application excludes absent values.
    @Override
    public boolean isEmpty(SerializerProvider provider, Optional<Instant> value) {
      return value == null || value.isEmpty();
    }

    @Override
    public void serialize(Optional<Instant> value, JsonGenerator gen, SerializerProvider provider)
        throws IOException {
      if (value.isPresent()) {
        gen.writeString(MILLISECONDS.format(value.get()));
      } else {
        gen.writeNull();
      }
    }
  }
}
