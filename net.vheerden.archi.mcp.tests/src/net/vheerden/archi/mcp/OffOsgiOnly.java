package net.vheerden.archi.mcp;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares that a test covers behaviour that exists only outside OSGi, so it is expected to
 * assumption-skip inside it. {@link AllPluginTestsRunner} lists such a skip without failing the class.
 *
 * <p>It goes on the test method, never on the class: any other test of the same class that starts to
 * skip inside OSGi must still fail it.</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface OffOsgiOnly {
}
