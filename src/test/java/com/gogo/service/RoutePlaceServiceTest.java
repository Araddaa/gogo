package com.gogo.service;
import com.gogo.config.ApiException;
import com.gogo.model.Place;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class RoutePlaceServiceTest{
    Place place(long id,String name){return new Place(id,1,"중구","11","서울",name,"서울 중구 테스트길",37.56,126.97,"TEST","test","v1",List.of("CITY"),"12",null,null);}
    JsonObject source(){var source=new JsonObject();var items=new JsonArray();items.add(RoutePlaceService.candidate(place(1,"기존 장소")));source.add("candidates",items);return source;}
    @Test void searchesNameRegionAddressAndCapsResults(){var list=List.of(place(1,"남산 공원"),place(2,"남산"),place(3,"시장"));assertEquals(2,RoutePlaceService.search(list,"남산").get(0).placeId());assertEquals(2,RoutePlaceService.search(list,"서울 남산").size());assertEquals(3,RoutePlaceService.search(list,"테스트길").size());assertThrows(ApiException.class,()->RoutePlaceService.search(list,"가"));}
    @Test void expandsFromTrustedCatalogWithoutChangingSource(){var source=source();var expanded=RoutePlaceService.expand(source,"2,1",List.of(place(2,"검색한 장소")));var chosen=RouteEditService.apply(expanded,"2,1");assertEquals("검색한 장소",chosen.getAsJsonArray("candidates").get(1).getAsJsonObject().get("name").getAsString());assertEquals(1,source.getAsJsonArray("candidates").size());assertThrows(ApiException.class,()->RoutePlaceService.expand(source,"99",List.of()));assertThrows(ApiException.class,()->RoutePlaceService.expand(source,"2,2",List.of(place(2,"a"))));}
    @Test void mergesSavedExtrasWithoutDuplicates(){var source=source();var extras=new JsonArray();extras.add(RoutePlaceService.candidate(place(1,"重複")));extras.add(RoutePlaceService.candidate(place(2,"new")));RoutePlaceService.merge(source,extras);assertEquals(2,source.getAsJsonArray("candidates").size());assertEquals("기존 장소",source.getAsJsonArray("candidates").get(0).getAsJsonObject().get("name").getAsString());}
}
