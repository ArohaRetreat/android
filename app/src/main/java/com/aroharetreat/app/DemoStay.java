package com.aroharetreat.app;

import static com.aroharetreat.app.NativeSession.*;
import static com.aroharetreat.app.NativeViews.today;

import java.time.*;
import java.util.*;
import org.json.*;

/** A separate in-memory resort. It has no credentials or transport. */
final class DemoStay {
  boolean alerts, read;
  JSONObject profile =
      obj(
          "name",
          "Anu Rao",
          "phone",
          "+1 202 555 0136",
          "email",
          "visitor@example.test",
          "version",
          1,
          "id",
          "demo");
  JSONObject wallet =
      obj("creditsAvailable", 200, "creditsReserved", 0, "name", "Visitor", "version", 1);
  JSONObject photo, quote;
  boolean verified;
  JSONArray rooms = new JSONArray(),
      payments = new JSONArray(),
      blocks = new JSONArray(),
      entries = new JSONArray();
  List<JSONObject> visits = new ArrayList<>();

  DemoStay() {
    for (String k : new String[] {"Tree house", "Cottage", "Garden room"})
      rooms.put(
          obj(
              "id",
              k,
              "name",
              k,
              "available",
              true,
              "active",
              true,
              "capacity",
              2,
              "rate",
              600000,
              "version",
              1));
    for (int i : new int[] {0, 5}) {
      quote =
          obj(
              "arrival",
              today().plusDays(i).toString(),
              "departure",
              today().plusDays(i + 1).toString(),
              "guests",
              2,
              "kind",
              "private",
              "adults",
              2,
              "total",
              600000);
      reserve(i == 0 ? "confirmed" : "pending_approval");
    }
  }

  JSONObject reserve(String state) {
    int n = visits.size() + 1;
    JSONObject b =
        merge(
            quote,
            obj(
                "id",
                "demo-" + n,
                "reference",
                "DEMO-10" + n,
                "status",
                state,
                "version",
                1,
                "guestName",
                profile.optString("name")));
    visits.add(0, b);
    return b;
  }

  JSONObject find(String key) {
    return visits.stream().filter(v -> id(v).equals(key)).findFirst().orElse(null);
  }

  JSONObject list(JSONArray a) {
    return obj("items", a);
  }

  JSONObject respond(String path, JSONObject body, boolean host) {
    JSONObject data = body == null ? obj() : body;
    String op = path.split("[?]")[0].replace("booking/", "");
    if (op.startsWith("guest-identity/")) {
      switch (op) {
        case "guest-identity/upload" -> {
          photo = data;
          verified = false;
        }
        case "guest-identity/preview" -> {
          return photo;
        }
        case "guest-identity/verify" -> verified = true;
        case "guest-identity/remove" -> photo = null;
      }
      return obj(
          "canInspect",
          true,
          "canUpload",
          true,
          "document",
          photo == null ? null : obj("version", "demo", "status", verified ? "verified" : "saved"));
    }
    if (op.equals("platform")) {
      op = data.optString("operation");
      data = child(data, "input");
    }
    JSONObject b = find(id(data));
    switch (op) {
      case "state":
        return obj(
            "bookings",
            new JSONArray(visits),
            "actor",
            obj("id", "demo", "role", host ? "host" : "guest", "bookingAccess", "manager"),
            "profile",
            profile,
            "units",
            rooms,
            "blocks",
            blocks);
      case "reservation-detail":
        return b;
      case "guest-contact":
        return profile;
      case "profile":
        return merge(profile, data);
      case "availability":
        return obj("available", true, "units", rooms);
      case "quote", "change-quote", "quoteManualBooking":
        {
          long nights =
              java.time.temporal.ChronoUnit.DAYS.between(
                  LocalDate.parse(data.optString("arrival")),
                  LocalDate.parse(data.optString("departure")));
          int guests = data.optInt("adults") + array(data, "childrenAges").length();
          long amount =
              Math.max(
                  0,
                  ("day".equals(data.optString("kind"))
                          ? 120000L * guests
                          : nights * 600000 * ((guests + 1) / 2))
                      - 100L
                          * Math.min(
                              data.optInt("redeemCredits"), wallet.optInt("creditsAvailable")));
          quote =
              merge(
                  merge(obj(), data),
                  obj("id", "preview", "guests", guests, "total", amount, "totalPaise", amount));
          return quote;
        }
      case "create", "createManualBooking":
        return reserve(op.equals("create") ? "pending_approval" : "confirmed");
      case "change-request":
        return merge(b, obj("changeRequest", quote));
      case "booking-action":
        {
          String a = data.optString("action");
          switch (a) {
            case "accept_event":
              merge(
                  b,
                  obj(
                      "total",
                      child(b, "currentOffer").opt("amount"),
                      "quoteAccepted",
                      true,
                      "currentOffer",
                      null));
              break;
            case "offer_event":
              merge(
                  b,
                  obj(
                      "currentOffer",
                      obj("amount", data.opt("amount"), "status", "pending", "id", "offer")));
              break;
            case "withdraw_offer":
              merge(b, obj("currentOffer", null));
              break;
            case "approve_change", "decline_change":
              if (a.equals("approve_change"))
                for (String k : new String[] {"arrival", "departure", "total"})
                  merge(b, obj(k, child(b, "changeRequest").opt(k)));
              merge(b, obj("changeRequest", null));
              break;
            default:
              String status =
                  Map.of(
                          "approve",
                          "confirmed",
                          "decline",
                          "declined",
                          "cancel",
                          "cancelled",
                          "complete",
                          "completed",
                          "checkin",
                          "checked_in",
                          "no_show",
                          "no_show")
                      .get(a);
              if (status == null) return null;
              merge(b, obj("status", status));
          }
          return merge(b, obj("version", b.optInt("version") + 1));
        }
      case "block":
        blocks.put(merge(data, obj("id", UUID.randomUUID().toString())));
        return obj();
      case "unblock":
        for (int i = 0; i < blocks.length(); i++)
          if (id(blocks.optJSONObject(i)).equals(id(data))) blocks.remove(i);
        return obj();
      case "unit", "readiness":
        for (int i = 0; i < rooms.length(); i++)
          if (id(rooms.optJSONObject(i)).equals(id(data)))
            return merge(rooms.optJSONObject(i), data);
        return null;
      case "listHostReservations", "listCustomerReservations":
        return list(new JSONArray(visits));
      case "lookupCustomers":
        return list(new JSONArray().put(profile));
      case "getMyLoyalty", "getCustomerLoyalty":
        return wallet;
      case "adjustCustomerCredits":
        int delta = data.optInt("credits");
        entries.put(obj("kind", "adjustment", "creditsDelta", delta));
        return merge(wallet, obj("creditsAvailable", wallet.optInt("creditsAvailable") + delta));
      case "listCustomerLoyaltyEntries", "listMyLoyaltyEntries":
        return list(entries);
      case "listStudioDocuments", "listMyDocuments":
        return list(
            new JSONArray()
                .put(
                    obj(
                        "id",
                        "sample",
                        "number",
                        "DEMO-101",
                        "bookingId",
                        "demo-1",
                        "totalPaise",
                        600000)));
      case "downloadDocument":
        return obj(
            "filename",
            "Demo.pdf",
            "contentBase64",
            "JVBERi0xLjMKJZOMi54gUmVwb3J0TGFiIEdlbmVyYXRlZCBQREYgZG9jdW1lbnQgKG9wZW5zb3VyY2UpCjEgMCBvYmoKPDwKL0YxIDIgMCBSCj4+CmVuZG9iagoyIDAgb2JqCjw8Ci9CYXNlRm9udCAvSGVsdmV0aWNhIC9FbmNvZGluZyAvV2luQW5zaUVuY29kaW5nIC9OYW1lIC9GMSAvU3VidHlwZSAvVHlwZTEgL1R5cGUgL0ZvbnQKPj4KZW5kb2JqCjMgMCBvYmoKPDwKL0NvbnRlbnRzIDcgMCBSIC9NZWRpYUJveCBbIDAgMCA0MjAgMzAwIF0gL1BhcmVudCA2IDAgUiAvUmVzb3VyY2VzIDw8Ci9Gb250IDEgMCBSIC9Qcm9jU2V0IFsgL1BERiAvVGV4dCAvSW1hZ2VCIC9JbWFnZUMgL0ltYWdlSSBdCj4+IC9Sb3RhdGUgMCAvVHJhbnMgPDwKCj4+IAogIC9UeXBlIC9QYWdlCj4+CmVuZG9iago0IDAgb2JqCjw8Ci9QYWdlTW9kZSAvVXNlTm9uZSAvUGFnZXMgNiAwIFIgL1R5cGUgL0NhdGFsb2cKPj4KZW5kb2JqCjUgMCBvYmoKPDwKL0F1dGhvciAoYW5vbnltb3VzKSAvQ3JlYXRpb25EYXRlIChEOjIwMjYxMjE2MDg1MjI2KzA1JzAwJykgL0NyZWF0b3IgKGFub255bW91cykgL0tleXdvcmRzICgpIC9Nb2REYXRlIChEOjIwMjYxMjE2MDg1MjI2KzA1JzAwJykgL1Byb2R1Y2VyIChSZXBvcnRMYWIgUERGIExpYnJhcnkgLSBcKG9wZW5zb3VyY2VcKSkgCiAgL1N1YmplY3QgKHVuc3BlY2lmaWVkKSAvVGl0bGUgKHVudGl0bGVkKSAvVHJhcHBlZCAvRmFsc2UKPj4KZW5kb2JqCjYgMCBvYmoKPDwKL0NvdW50IDEgL0tpZHMgWyAzIDAgUiBdIC9UeXBlIC9QYWdlcwo+PgplbmRvYmoKNyAwIG9iago8PAovRmlsdGVyIFsgL0FTQ0lJODVEZWNvZGUgL0ZsYXRlRGVjb2RlIF0gL0xlbmd0aCAyMjcKPj4Kc3RyZWFtCkdhcnAjNiM0PiYmO0svVV5aJUUxVTwtLktGJitaSTY7OFNuSyVEO2QyNVNFUD5tOjdWMjEiYz1jRzhwKGJXTEo7W2ddVi1pKXRuRCJBLXM5LGBQXm9OQyQudV4iY0FUJnNAP2tHKVolK2hjYWIycDxFa3VAOFNSK1ZOZEAvVVxUZDkyPy1ib1YqOlBaa2kzYk4wblhXRVM7SW4yUTFrTXVsXEBVcytrVmJubm5WQmw5b0xoLEVmc189R01ETiEqR3A7dUQ7dWc0Y2QmK0NmKkMiT2VkISNJJldELz4sLidRcn4+ZW5kc3RyZWFtCmVuZG9iagp4cmVmCjAgOAowMDAwMDAwMDAwIDY1NTM1IGYgCjAwMDAwMDAwNjEgMDAwMDAgbiAKMDAwMDAwMDA5MiAwMDAwMCBuIAowMDAwMDAwMTk5IDAwMDAwIG4gCjAwMDAwMDAzOTIgMDAwMDAgbiAKMDAwMDAwMDQ2MCAwMDAwMCBuIAowMDAwMDAwNzIxIDAwMDAwIG4gCjAwMDAwMDA3ODAgMDAwMDAgbiAKdHJhaWxlcgo8PAovSUQgCls8YmI5ZTQzOWYwZmJlN2IwOTA1NmJjNzNhMGNmMmM3MDc+PGJiOWU0MzlmMGZiZTdiMDkwNTZiYzczYTBjZjJjNzA3Pl0KJSBSZXBvcnRMYWIgZ2VuZXJhdGVkIFBERiBkb2N1bWVudCAtLSBkaWdlc3QgKG9wZW5zb3VyY2UpCgovSW5mbyA1IDAgUgovUm9vdCA0IDAgUgovU2l6ZSA4Cj4+CnN0YXJ0eHJlZgoxMDk3CiUlRU9GCg==");
      case "reviewPrivateFeedback":
        return list(
            new JSONArray()
                .put(
                    obj(
                        "bookingReference",
                        "DEMO-101",
                        "rating",
                        5,
                        "comment",
                        "A peaceful stay.")));
      case "getFinancialSummary":
        return obj("version", 1, "balanceDuePaise", b.optLong("total") - b.optLong("paid"));
      case "recordPayment":
        payments.put(
            merge(data, obj("bookingReference", b.optString("reference"), "bookingId", id(b))));
        return merge(b, obj("paid", b.optLong("paid") + data.optLong("amountPaise")));
      case "listPaymentLedger":
        return list(payments);
      default:
        return null;
    }
  }
}
