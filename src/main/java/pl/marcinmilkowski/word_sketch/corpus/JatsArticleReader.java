package pl.marcinmilkowski.word_sketch.corpus;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads article metadata and body headings from a Frontiers JATS file. The DTD named in the
 * DOCTYPE is never loaded.
 */
public final class JatsArticleReader {

    /**
     * "This article was submitted to Cognition, a section of the journal Frontiers in Psychology"
     * and the older "submitted to Frontiers in Cognition, a specialty of Frontiers in Psychology".
     */
    private static final Pattern SPECIALTY = Pattern.compile(
            "submitted to (?:the )?(?:Frontiers in )?(.+?),\\s+a (?:specialty|section)\\b");

    private static final ThreadLocal<DocumentBuilder> BUILDER = ThreadLocal.withInitial(JatsArticleReader::newBuilder);

    private JatsArticleReader() {}

    /** Reads one article; the id is the file name without {@code .xml}. */
    public static JatsArticle read(Path xml) throws IOException {
        Document doc;
        try {
            doc = BUILDER.get().parse(xml.toFile());
        } catch (SAXException e) {
            throw new IOException("Malformed JATS file " + xml + ": " + e.getMessage(), e);
        }
        Element root = doc.getDocumentElement();
        String id = xml.getFileName().toString().replaceFirst("\\.xml$", "");
        return new JatsArticle(id,
                text(first(root, "article-id", "pub-id-type", "doi")),
                text(first(root, "article-title", null, null)),
                year(root),
                category(root),
                specialty(root),
                abstractText(root),
                headings(root));
    }

    static String normalizeSpecialty(String raw) {
        return raw.replaceAll("\\s+", " ").strip();
    }

    /** The specialty named in a "This article was submitted to ..." note, or empty. */
    static String specialtyIn(String text) {
        Matcher m = SPECIALTY.matcher(text);
        return m.find() ? normalizeSpecialty(m.group(1)) : "";
    }

    private static String specialty(Element root) {
        NodeList fns = root.getElementsByTagName("fn");
        for (int i = 0; i < fns.getLength(); i++) {
            String s = specialtyIn(text((Element) fns.item(i)));
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    private static String abstractText(Element root) {
        NodeList abstracts = root.getElementsByTagName("abstract");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < abstracts.getLength(); i++) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(text((Element) abstracts.item(i)));
        }
        return sb.toString();
    }

    private static String year(Element root) {
        for (String type : new String[] {"epub", "collection", null}) {
            Element date = first(root, "pub-date", type == null ? null : "pub-type", type);
            if (date != null) {
                String y = text(first(date, "year", null, null));
                if (!y.isEmpty()) return y;
            }
        }
        return "";
    }

    /** The subject nested in the "heading" subject group, else its last subject other than the journal. */
    private static String category(Element root) {
        Element heading = first(root, "subj-group", "subj-group-type", "heading");
        if (heading == null) return "";
        String last = "";
        NodeList subjects = heading.getElementsByTagName("subject");
        for (int i = 0; i < subjects.getLength(); i++) {
            String s = text((Element) subjects.item(i));
            if (!s.isEmpty() && !s.equals("Psychology")) last = s;
        }
        return last;
    }

    private static List<JatsArticle.Heading> headings(Element root) {
        List<JatsArticle.Heading> out = new ArrayList<>();
        NodeList bodies = root.getElementsByTagName("body");
        if (bodies.getLength() > 0) collectSections((Element) bodies.item(0), List.of(), "", out);
        return out;
    }

    private static void collectSections(Element parent, List<String> path, String topSecType,
                                        List<JatsArticle.Heading> out) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element sec) || !sec.getTagName().equals("sec")) continue;
            String title = text(childElement(sec, "title"));
            String secType = path.isEmpty() ? sec.getAttribute("sec-type") : topSecType;
            List<String> secPath = path;
            if (!title.isEmpty()) {
                secPath = new ArrayList<>(path);
                secPath.add(title);
                secPath = List.copyOf(secPath);
                out.add(new JatsArticle.Heading(title, secPath, secType));
            }
            collectSections(sec, secPath, secType, out);
        }
    }

    private static Element childElement(Element parent, String tag) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(tag)) return e;
        }
        return null;
    }

    /** First descendant with the tag (and, if given, the attribute value). */
    private static Element first(Element scope, String tag, String attr, String value) {
        NodeList nodes = scope.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element e = (Element) nodes.item(i);
            if (attr == null || value.equals(e.getAttribute(attr))) return e;
        }
        return null;
    }

    private static String text(Element e) {
        return e == null ? "" : e.getTextContent().replaceAll("\\s+", " ").strip();
    }

    private static DocumentBuilder newBuilder() {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setValidating(false);
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            return f.newDocumentBuilder();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }
}
