package com.aroharetreat.app;

import java.util.*;
import org.json.*;

/**
 * Match the site's lowest-priced feasible combination. The backend always quotes the final price.
 */
final class RoomChoice {
  static JSONArray best(List<JSONObject> units, int adults, int children, long extra) {
    units.removeIf(
        u -> !u.optBoolean("active") || !u.optBoolean("available") || u.optLong("rate", -1) < 0);
    units.sort(Comparator.comparing(NativeSession::id));
    List<String> best = new ArrayList<>();
    long cost = Long.MAX_VALUE;
    if (units.size() > 9) return new JSONArray();
    for (int mask = 1; mask < 1 << units.size(); mask++) {
      int rooms = Integer.bitCount(mask);
      if (rooms > adults || adults > 2 * rooms || children > 2 * rooms) continue;
      int capacity = 0;
      long price = Math.max(0, adults + children - 2 * rooms) * extra;
      List<String> ids = new ArrayList<>();
      for (int i = 0; i < units.size(); i++)
        if ((mask & (1 << i)) != 0) {
          JSONObject u = units.get(i);
          capacity += Math.min(2, u.optInt("capacity"));
          price += u.optLong("rate");
          ids.add(NativeSession.id(u));
        }
      if (capacity >= adults
          && (price < cost
              || price == cost
                  && (rooms < best.size()
                      || rooms == best.size() && ids.toString().compareTo(best.toString()) < 0))) {
        cost = price;
        best = ids;
      }
    }
    return new JSONArray(best);
  }
}
