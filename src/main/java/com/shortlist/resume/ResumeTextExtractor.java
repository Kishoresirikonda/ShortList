package com.shortlist.resume;

import com.shortlist.common.exceptions.UnsupportedMediaTypeException;
import com.shortlist.parsing.TextNormalizer;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.mime.MediaType;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.xml.sax.SAXException;

@Component
public class ResumeTextExtractor {

    private static final Map<String, String> ALLOWED_MIME_EXTENSIONS = Map.of(
            "application/pdf", ".pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx",
            "application/msword", ".doc"
    );

    private final Tika tika;
    private final AutoDetectParser parser;
    private final TextNormalizer textNormalizer;
    private final int maxWriteLimit;

    public ResumeTextExtractor(
            TextNormalizer textNormalizer,
            @Value("${shortlist.parsing.max-write-limit:1000000}") int maxWriteLimit) {
        this.tika = new Tika();
        this.parser = new AutoDetectParser();
        this.textNormalizer = textNormalizer;
        this.maxWriteLimit = maxWriteLimit;
    }

    public String detectAllowedExtension(byte[] content) {
        String detected = tika.detect(content);
        MediaType parsed = MediaType.parse(detected);
        String baseType = parsed != null ? parsed.getBaseType().toString() : detected;

        String extension = ALLOWED_MIME_EXTENSIONS.get(baseType);
        if (extension == null) {
            throw new UnsupportedMediaTypeException(
                    "Unsupported file type '" + baseType + "'. Only PDF, DOCX, and DOC files are allowed");
        }
        return extension;
    }

    public String extractNormalizedText(InputStream inputStream)
            throws IOException, TikaException, SAXException {
        BodyContentHandler handler = new BodyContentHandler(maxWriteLimit);
        Metadata metadata = new Metadata();
        ParseContext context = new ParseContext();
        parser.parse(inputStream, handler, metadata, context);
        return textNormalizer.normalize(handler.toString());
    }
}
