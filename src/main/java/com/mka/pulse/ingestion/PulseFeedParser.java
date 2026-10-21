package com.mka.pulse.ingestion;

import com.mka.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Slf4j
@Component
public class PulseFeedParser {

    private static final int MAX_SUMMARY_LENGTH = 1000;
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]*>");
    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.RFC_1123_DATE_TIME,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ISO_DATE_TIME
    );

    public List<ParsedPulseArticle> parse(String xmlContent) {
        if (xmlContent == null || xmlContent.trim().isEmpty()) {
            throw new BadRequestException("Feed XML content cannot be empty");
        }

        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);

            // XXE Protection
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            DocumentBuilder db = dbf.newDocumentBuilder();
            Document doc = db.parse(new InputSource(new StringReader(xmlContent)));
            doc.getDocumentElement().normalize();

            String rootTag = doc.getDocumentElement().getNodeName();
            if ("rss".equalsIgnoreCase(rootTag) || doc.getElementsByTagName("item").getLength() > 0) {
                return parseRssItems(doc);
            } else if ("feed".equalsIgnoreCase(rootTag) || doc.getElementsByTagName("entry").getLength() > 0) {
                return parseAtomEntries(doc);
            } else {
                throw new BadRequestException("Unrecognized feed format. Expected RSS 2.0 or Atom root element");
            }

        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Malformed XML feed: {}", e.getMessage());
            throw new BadRequestException("Malformed or unparseable XML feed: " + e.getMessage());
        }
    }

    private List<ParsedPulseArticle> parseRssItems(Document doc) {
        List<ParsedPulseArticle> articles = new ArrayList<>();
        NodeList items = doc.getElementsByTagName("item");

        for (int i = 0; i < items.getLength(); i++) {
            Node node = items.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            Element elem = (Element) node;

            String title = cleanText(getTagText(elem, "title"));
            String rawLink = getTagText(elem, "link");
            if (rawLink.isBlank()) {
                rawLink = getTagText(elem, "guid");
            }
            if (title.isBlank() || rawLink.isBlank()) {
                // Skip malformed entry missing link or title
                continue;
            }

            try {
                String normalizedUrl = PulseUrlNormalizer.normalizeUrl(rawLink);
                String urlHash = PulseUrlNormalizer.calculateSha256Hash(normalizedUrl);
                String summary = cleanSnippet(getTagText(elem, "description"));
                String imageUrl = extractRssImage(elem);
                Instant publishedAt = parsePublishedDate(getTagText(elem, "pubDate"));

                articles.add(ParsedPulseArticle.builder()
                        .title(title)
                        .summary(summary)
                        .content(summary)
                        .sourceUrl(normalizedUrl)
                        .sourceUrlHash(urlHash)
                        .imageUrl(imageUrl)
                        .publishedAt(publishedAt)
                        .build());
            } catch (Exception e) {
                log.debug("Skipping invalid RSS item '{}': {}", title, e.getMessage());
            }
        }

        return articles;
    }

    private List<ParsedPulseArticle> parseAtomEntries(Document doc) {
        List<ParsedPulseArticle> articles = new ArrayList<>();
        NodeList entries = doc.getElementsByTagName("entry");

        for (int i = 0; i < entries.getLength(); i++) {
            Node node = entries.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            Element elem = (Element) node;

            String title = cleanText(getTagText(elem, "title"));
            String rawLink = extractAtomLink(elem);
            if (title.isBlank() || rawLink.isBlank()) {
                continue;
            }

            try {
                String normalizedUrl = PulseUrlNormalizer.normalizeUrl(rawLink);
                String urlHash = PulseUrlNormalizer.calculateSha256Hash(normalizedUrl);

                String summary = cleanSnippet(getTagText(elem, "summary"));
                if (summary.isBlank()) {
                    summary = cleanSnippet(getTagText(elem, "content"));
                }

                String imageUrl = extractAtomImage(elem);
                String rawDate = getTagText(elem, "published");
                if (rawDate.isBlank()) {
                    rawDate = getTagText(elem, "updated");
                }
                Instant publishedAt = parsePublishedDate(rawDate);

                articles.add(ParsedPulseArticle.builder()
                        .title(title)
                        .summary(summary)
                        .content(summary)
                        .sourceUrl(normalizedUrl)
                        .sourceUrlHash(urlHash)
                        .imageUrl(imageUrl)
                        .publishedAt(publishedAt)
                        .build());
            } catch (Exception e) {
                log.debug("Skipping invalid Atom entry '{}': {}", title, e.getMessage());
            }
        }

        return articles;
    }

    private String getTagText(Element parent, String tagName) {
        NodeList nodes = parent.getElementsByTagName(tagName);
        if (nodes.getLength() > 0 && nodes.item(0) != null) {
            return nodes.item(0).getTextContent();
        }
        return "";
    }

    private String extractRssImage(Element elem) {
        // Check <enclosure type="image/..." url="...">
        NodeList enclosures = elem.getElementsByTagName("enclosure");
        for (int i = 0; i < enclosures.getLength(); i++) {
            Element enc = (Element) enclosures.item(i);
            String url = enc.getAttribute("url");
            String type = enc.getAttribute("type");
            if (!url.isBlank() && (type.isBlank() || type.startsWith("image/"))) {
                return url.trim();
            }
        }

        // Check media:content or media:thumbnail
        NodeList media = elem.getElementsByTagNameNS("*", "content");
        for (int i = 0; i < media.getLength(); i++) {
            Element m = (Element) media.item(i);
            String url = m.getAttribute("url");
            if (!url.isBlank()) return url.trim();
        }

        NodeList thumbnails = elem.getElementsByTagNameNS("*", "thumbnail");
        for (int i = 0; i < thumbnails.getLength(); i++) {
            Element t = (Element) thumbnails.item(i);
            String url = t.getAttribute("url");
            if (!url.isBlank()) return url.trim();
        }

        return null;
    }

    private String extractAtomLink(Element elem) {
        NodeList links = elem.getElementsByTagName("link");
        String fallbackLink = "";
        for (int i = 0; i < links.getLength(); i++) {
            Element linkElem = (Element) links.item(i);
            String rel = linkElem.getAttribute("rel");
            String href = linkElem.getAttribute("href");
            if (href.isBlank()) continue;

            if ("alternate".equalsIgnoreCase(rel) || rel.isBlank()) {
                return href.trim();
            }
            if (fallbackLink.isBlank()) {
                fallbackLink = href.trim();
            }
        }
        return fallbackLink;
    }

    private String extractAtomImage(Element elem) {
        NodeList links = elem.getElementsByTagName("link");
        for (int i = 0; i < links.getLength(); i++) {
            Element linkElem = (Element) links.item(i);
            String rel = linkElem.getAttribute("rel");
            String type = linkElem.getAttribute("type");
            String href = linkElem.getAttribute("href");
            if (!href.isBlank() && "enclosure".equalsIgnoreCase(rel) && type.startsWith("image/")) {
                return href.trim();
            }
        }
        return null;
    }

    public static String cleanText(String input) {
        if (input == null) return "";
        String withoutTags = HTML_TAG_PATTERN.matcher(input).replaceAll(" ");
        return withoutTags.replaceAll("\\s+", " ").trim();
    }

    public static String cleanSnippet(String input) {
        String cleaned = cleanText(input);
        if (cleaned.length() > MAX_SUMMARY_LENGTH) {
            return cleaned.substring(0, MAX_SUMMARY_LENGTH).trim() + "...";
        }
        return cleaned;
    }

    public static Instant parsePublishedDate(String dateString) {
        if (dateString == null || dateString.isBlank()) {
            return Instant.now();
        }

        String trimmed = dateString.trim();
        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try {
                return OffsetDateTime.parse(trimmed, formatter).toInstant();
            } catch (Exception ignored) {
            }
        }

        try {
            return Instant.parse(trimmed);
        } catch (Exception ignored) {
        }

        return Instant.now();
    }
}
