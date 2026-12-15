package io.github.samuelkritz.sparkpoint.chain;

import io.github.samuelkritz.sparkpoint.geo.GeoPoint;
import io.github.samuelkritz.sparkpoint.xml.SchemaCheckedXml;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import javax.xml.validation.Schema;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Reads a supply chain from the XML format defined by {@code supply-chain.xsd}.
 *
 * <p>Checking happens in two stages. The schema checks the shape of the file and reports problems
 * with line numbers. If the shape is right, {@link SupplyChain#of} checks that the chain makes
 * sense as a whole. Either way the caller gets one {@link InvalidSupplyChainException} listing
 * every problem found at that stage.
 */
public final class SupplyChainXmlReader {

    /** Compiled once; a {@link Schema} is immutable and safe to share between threads. */
    private static final Schema SCHEMA = SchemaCheckedXml.schema(SupplyChainXmlReader.class, "supply-chain.xsd");

    private SupplyChainXmlReader() {}

    /**
     * Reads a supply chain. The caller opens and closes the stream.
     *
     * @throws InvalidSupplyChainException if the content is not well-formed XML, does not match the
     *     schema, or does not describe a usable chain
     * @throws UncheckedIOException if the stream cannot be read
     */
    public static SupplyChain read(InputStream xml) {
        Document document = SchemaCheckedXml.parse(xml, SCHEMA, InvalidSupplyChainException::new);

        List<Node> nodes = new ArrayList<>();
        NodeList nodeElements = document.getElementsByTagName("node");
        for (int i = 0; i < nodeElements.getLength(); i++) {
            nodes.add(toNode((Element) nodeElements.item(i)));
        }

        List<String> problems = new ArrayList<>();
        List<Route> routes = new ArrayList<>();
        NodeList routeElements = document.getElementsByTagName("route");
        for (int i = 0; i < routeElements.getLength(); i++) {
            Element element = (Element) routeElements.item(i);
            try {
                routes.add(toRoute(element));
            } catch (IllegalArgumentException routeToItself) {
                // The one rule Route enforces itself. Record it and carry on, so that it is reported
                // together with whatever SupplyChain finds rather than instead of it.
                problems.add(routeToItself.getMessage());
            }
        }

        try {
            SupplyChain chain = SupplyChain.of(nodes, routes);
            if (problems.isEmpty()) {
                return chain;
            }
        } catch (InvalidSupplyChainException invalid) {
            problems.addAll(invalid.problems());
        }
        throw new InvalidSupplyChainException(problems);
    }

    private static Route toRoute(Element element) {
        // The schema has already checked that the hours are decimals of zero or more.
        OptionalDouble delayHours = element.hasAttribute("delayHours")
                ? OptionalDouble.of(Double.parseDouble(element.getAttribute("delayHours")))
                : OptionalDouble.empty();
        return new Route(
                new NodeId(element.getAttribute("from")),
                new NodeId(element.getAttribute("to")),
                Double.parseDouble(element.getAttribute("transitHours")),
                delayHours);
    }

    private static Node toNode(Element element) {
        return new Node(
                new NodeId(element.getAttribute("id")),
                element.getAttribute("name"),
                NodeType.valueOf(element.getAttribute("type").toUpperCase(Locale.ROOT)),
                new GeoPoint(
                        Double.parseDouble(element.getAttribute("latitude")),
                        Double.parseDouble(element.getAttribute("longitude"))));
    }
}
