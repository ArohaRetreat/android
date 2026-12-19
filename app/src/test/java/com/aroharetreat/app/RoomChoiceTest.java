package com.aroharetreat.app;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

public final class RoomChoiceTest {
  private static JSONObject room(String id, int rate, int capacity, boolean available) throws JSONException {
    return new JSONObject()
        .put("id", id)
        .put("rate", rate)
        .put("capacity", capacity)
        .put("active", true)
        .put("available", available);
  }

  @Test
  public void choosesTheLowestPricedAvailableRoomWithEnoughCapacity() throws JSONException {
    var units = new ArrayList<>(List.of(
        room("unavailable", 20, 2, false),
        room("single", 30, 1, true),
        room("garden", 80, 2, true),
        room("terrace", 120, 2, true)));
    JSONArray result = RoomChoice.best(units, 2, 0, 0);
    assertEquals(1, result.length());
    assertEquals("garden", result.getString(0));
  }

  @Test
  public void returnsEmptyWhenNoRoomMeetsThePartySize() throws JSONException {
    var units = new ArrayList<>(List.of(room("garden", 80, 2, true)));
    assertEquals(0, RoomChoice.best(units, 3, 0, 0).length());
  }
}
