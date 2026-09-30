package com.gogo.ai;

import com.gogo.config.Json;
import com.gogo.model.*;
import com.gogo.service.*;
import com.google.gson.*;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Offline fixed-catalog evaluation through the actual serving validation/ranking path. */
public final class EvaluateTarotSlm {
    public static void main(String[] args)throws Exception{
        if(args.length!=5)throw new IllegalArgumentException("Usage: EvaluateTarotSlm CATALOG CASES OUTPUT VARIANT ENDPOINT_OR_rules");
        JsonObject catalog=JsonParser.parseString(Files.readString(Path.of(args[0]),StandardCharsets.UTF_8)).getAsJsonObject();
        List<Place> places=Arrays.asList(Json.GSON.fromJson(catalog.get("places"),Place[].class));
        Map<String,String> config=Map.of("GOGO_SLM_ENABLED",Boolean.toString(!args[4].equals("rules")),"GOGO_SLM_MODEL",args[3],"GOGO_SLM_ENDPOINT",args[4]);
        var engine=new RecommendationService(places,new TarotSlmService(()->config,null));
        Path output=Path.of(args[2]).toAbsolutePath();Files.createDirectories(output.getParent());
        try(var writer=Files.newBufferedWriter(output,StandardCharsets.UTF_8)){
            for(String line:Files.readAllLines(Path.of(args[1]),StandardCharsets.UTF_8)){
                if(line.isBlank())continue;
                JsonObject row=JsonParser.parseString(line).getAsJsonObject();if(!"proposal".equals(row.get("task").getAsString()))continue;
                JsonObject input=row.getAsJsonObject("input");int[] order=new int[78];for(int i=0;i<78;i++)order[i]=i;
                TarotReading reading=new TarotReading(order);JsonArray cards=input.getAsJsonArray("cards");
                for(int slot=0;slot<3;slot++){
                    JsonObject card=cards.get(slot).getAsJsonObject();int index=TarotDeck.byId(card.get("cardId").getAsString()).orElseThrow().getIndex();
                    reading.turned()[index]=card.get("reversed").getAsBoolean();reading.place(slot,index);reading.reveal(slot);
                }
                Map<String,Object> stored=new HashMap<>();stored.put(TarotReading.SESSION_KEY,reading);
                HttpSession session=(HttpSession)Proxy.newProxyInstance(HttpSession.class.getClassLoader(),new Class<?>[]{HttpSession.class},(proxy,method,values)->switch(method.getName()){
                    case "getAttribute"->stored.get(values[0]);case "setAttribute"->{stored.put((String)values[0],values[1]);yield null;}default->null;
                });
                JsonObject body=TarotGame.recommendationBody(reading,input.getAsJsonObject("tripCondition"));body.add("sessionPreference",input.get("preferences"));
                if(input.has("requestedRegionId"))body.getAsJsonObject("gamePayload").add("regionId",input.get("requestedRegionId"));
                long started=System.nanoTime();var result=engine.recommend(body,session);
                JsonObject prediction=new JsonObject();prediction.addProperty("caseId",row.get("caseId").getAsString());prediction.addProperty("variant",args[3]);
                prediction.addProperty("elapsedMs",(System.nanoTime()-started)/1_000_000.0);prediction.add("result",Json.GSON.toJsonTree(result));
                writer.write(prediction.toString());writer.newLine();writer.flush();
            }
        }
        System.out.println("Evaluation predictions saved; human ratings and release gate remain required.");
    }
    private EvaluateTarotSlm(){}
}
