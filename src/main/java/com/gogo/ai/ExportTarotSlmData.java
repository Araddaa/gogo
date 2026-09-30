package com.gogo.ai;

import com.gogo.config.Json;
import com.gogo.repository.TravelRepository;
import com.gogo.service.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Read-only DB export. No schema initialization, imports, or user/session data. */
public final class ExportTarotSlmData {
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2 || (args.length == 2 && !"--with-places".equals(args[1])))
            throw new IllegalArgumentException("Usage: ExportTarotSlmData OUTPUT.json [--with-places]");
        Map<String,Object> out=new LinkedHashMap<>();
        out.put("schemaVersion", "TAROT-SLM-DATA-V1"); out.put("deckVersion", TarotDeck.VERSION);
        out.put("promptVersion", TarotSlmPrompts.VERSION); out.put("proposePrompt", TarotSlmPrompts.PROPOSE); out.put("reasonsPrompt", TarotSlmPrompts.REASONS);
        out.put("rightsStatus", "UNREVIEWED"); out.put("provinces", NationalAreas.ALL); out.put("themes", TravelRules.LABELS);
        List<Map<String,Object>> meanings=new ArrayList<>();
        for(var card:TarotDeck.all())for(boolean reversed:List.of(false,true))
            meanings.add(Map.of("cardId",card.getId(),"name",card.getName(),"reversed",reversed,
                    "keyword",reversed?card.getReversed():card.getUpright(),"meaning",reversed?card.getTravelDown():card.getTravelUp(),
                    "themes",reversed?card.getThemesDown():card.getThemesUp()));
        out.put("meanings",meanings);
        var places=args.length==2?new TravelRepository().places():List.of();
        out.put("places",places);
        Path path=Path.of(args[0]).toAbsolutePath();Files.createDirectories(path.getParent());
        Files.writeString(path,Json.GSON.toJson(out),StandardCharsets.UTF_8);
        System.out.println("Exported "+meanings.size()+" meanings and "+places.size()+" eligible places; rights and human review remain pending.");
    }
    private ExportTarotSlmData(){}
}
