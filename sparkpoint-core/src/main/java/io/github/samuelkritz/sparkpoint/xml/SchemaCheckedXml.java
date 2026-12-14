package io.github.samuelkritz.sparkpoint.xml;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Parses an XML file and checks it against a schema, refusing DOCTYPE declarations. Each file format
 * has its own reader and its own exception; this class does the part they share.
 */
public final class SchemaCheckedXml {

    private SchemaCheckedXml() {}

    /**
     * Loads and compiles a schema that ships next to {@code owner} on the classpath. Call it once per
     * format: a {@link Schema} is immutable and safe to share between threads.
     *
     * @throws IllegalStateException if the schema is missing or not valid, which is a build fault
     */
    public static Schema schema(Class<?> owner, String resource) {
        URL schema = owner.getResource(resource);
        if (schema == null) {
            throw new IllegalStateException("built-in schema " + resource + " is missing from the classpath");
        }
        try {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            return factory.newSchema(schema);
        } catch (SAXException e) {
            throw new IllegalStateException("built-in schema " + resource + " is not valid", e);
        }
    }

    /**
     * Parses and schema-checks, so that everything read from the returned document is known to be
     * present and well-typed. The caller opens and closes the stream.
     *
     * @param invalid turns the problems found, each starting "line N: ", into the format's own
     *     exception, which is then thrown
     * @throws UncheckedIOException if the stream cannot be read
     */
    public static Document parse(
            InputStream xml, Schema schema, Function<List<String>, ? extends RuntimeException> invalid) {
        Objects.requireNonNull(xml, "xml");
        ProblemCollector collector = new ProblemCollector();
        Document document;
        try {
            DocumentBuilder builder = newSecureFactory(schema).newDocumentBuilder();
            builder.setErrorHandler(collector);
            document = builder.parse(xml);
        } catch (SAXParseException notWellFormed) {
            // A fatal error: the parser cannot continue, so this is the only problem there is to report.
            throw invalid.apply(List.of(describe(notWellFormed)));
        } catch (SAXException | ParserConfigurationException e) {
            throw new IllegalStateException("could not set up the XML parser", e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!collector.problems.isEmpty()) {
            throw invalid.apply(collector.problems);
        }
        return document;
    }

    private static DocumentBuilderFactory newSecureFactory(Schema schema) throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setSchema(schema);
        factory.setNamespaceAware(true);
        // A SparkPoint file may come from someone else. Refusing DOCTYPE declarations outright closes
        // off external-entity and entity-expansion attacks, and no format has a use for them.
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory;
    }

    private static String describe(SAXParseException problem) {
        // Schema messages start with a rule code such as "cvc-complex-type.4: ", which means nothing to a user.
        String message = problem.getMessage().replaceFirst("^cvc-[^:]+: ", "");
        return "line " + problem.getLineNumber() + ": " + message;
    }

    /** Gathers schema violations instead of stopping at the first one. */
    private static final class ProblemCollector implements ErrorHandler {

        private final List<String> problems = new ArrayList<>();

        @Override
        public void warning(SAXParseException warning) {
            problems.add(describe(warning));
        }

        @Override
        public void error(SAXParseException error) {
            problems.add(describe(error));
        }

        @Override
        public void fatalError(SAXParseException fatal) throws SAXParseException {
            // Not recoverable: rethrow so parse() reports it once, on its own.
            throw fatal;
        }
    }
}
