package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.gogo.model.TarotArtStyle;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TarotArtworkTest {
    @Test void everyCardHasItsOwnDecodablePortraitAndMatchingPrompt() throws Exception {
        var root = Path.of("src/main/webapp");
        Set<String> fingerprints = new HashSet<>();
        for (var style : TarotArtStyle.values()) {
            String promptFile = style == TarotArtStyle.CLASSIC ? "tarot-art-prompts.json" : "tarot-cute-prompts.json";
            verifyStyle(root, style, promptFile, fingerprints);
        }
    }

    private void verifyStyle(Path root, TarotArtStyle style, String promptFile, Set<String> fingerprints) throws Exception {
        var prompts = JsonParser.parseString(Files.readString(Path.of("docs", promptFile)))
                .getAsJsonObject().getAsJsonArray("cards");
        Set<String> promptIds = new HashSet<>();
        for (var entry : prompts) {
            var prompt = entry.getAsJsonObject();
            String id = prompt.get("id").getAsString();
            assertTrue(promptIds.add(id), "Duplicate prompt: " + id);
            var card = TarotDeck.byId(id).orElseThrow();
            assertEquals(card.getEnglish(), prompt.get("name").getAsString(), id);
            assertFalse(prompt.get("scene").getAsString().isBlank(), id);
        }
        assertEquals(TarotDeck.SIZE, promptIds.size());

        for (var card : TarotDeck.all()) {
            String id = card.getId();
            assertTrue(promptIds.contains(id), "Missing prompt: " + id);
            Path file = root.resolve(style.getImageDirectory().substring(1)).resolve(id + ".jpg");
            assertTrue(Files.isRegularFile(file), "Missing artwork: " + id);
            assertTrue(Files.size(file) < 500_000, "Artwork must be web-sized: " + id);
            BufferedImage image = ImageIO.read(file.toFile());
            assertNotNull(image, "Invalid image: " + id);
            assertTrue(image.getWidth() >= 500, "Artwork must stay clear on high-density screens: " + id);
            double aspect = (double) image.getWidth() / image.getHeight();
            assertTrue(aspect >= 0.55 && aspect <= 0.68, "Portrait proportions: " + id);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
            assertTrue(fingerprints.add(hash), "Duplicated artwork across cards/styles: " + style + "/" + id);
        }
        try (var images = Files.list(root.resolve(style.getImageDirectory().substring(1)))) {
            assertEquals(TarotDeck.SIZE, images.filter(p -> p.toString().endsWith(".jpg")).count());
        }
    }
}
