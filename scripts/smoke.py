#!/usr/bin/env python3
"""Verify the Compose deployment through the public and internal-facing HTTP APIs."""

import base64
import json
import os
import sys
import time
from decimal import Decimal
from urllib.error import HTTPError
from urllib.request import Request, urlopen

ORDER = os.environ.get("ORDER_URL", "http://127.0.0.1:8080").rstrip("/")
NOTIFICATION = os.environ.get("NOTIFICATION_URL", "http://127.0.0.1:8081").rstrip("/")
CLIENT = "client:client123"
OTHER_CLIENT = "client2:client2123"
STAFF = "staff:staff123"


def request(base, path, account=None, method="GET", body=None, expected=200):
    headers = {}
    if account:
        token = base64.b64encode(account.encode()).decode()
        headers["Authorization"] = "Basic " + token
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    url = base + path
    req = Request(url, method=method, data=data, headers=headers)
    try:
        with urlopen(req, timeout=8) as response:
            status, payload = response.status, response.read()
    except HTTPError as response:
        status, payload = response.code, response.read()
    check(status == expected, f"{method} {url}: expected HTTP {expected}, got {status}: {payload!r}")
    if not payload:
        return None
    if status >= 400:
        return payload
    return json.loads(payload, parse_float=Decimal)


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def wait_for(description, predicate, timeout=60):
    deadline = time.monotonic() + timeout
    while True:
        try:
            result = predicate()
            if result:
                return result
            error = "condition was false"
        except (OSError, AssertionError) as failure:
            error = str(failure)
        if time.monotonic() >= deadline:
            raise AssertionError(f"Timed out waiting for {description}: {error}")
        time.sleep(1)


def change(order_id, status, reason=None, account=STAFF, expected=200):
    body = {"status": status}
    if reason is not None:
        body["reason"] = reason
    return request(ORDER, f"/api/orders/{order_id}/status", account, "PATCH", body, expected)


def create(item):
    return request(ORDER, "/api/orders", CLIENT, "POST", {"items": [item]}, 201)


def main():
    for service in (ORDER, NOTIFICATION):
        wait_for(f"healthy service at {service}",
                 lambda: request(service, "/actuator/health")["status"] == "UP")
    with urlopen(ORDER + "/", timeout=8) as response:
        check(b"FoodReady" in response.read(), "UI is missing")
    print("Both services are UP and the UI is available", flush=True)

    request(ORDER, "/api/orders", expected=401)
    request(NOTIFICATION, "/api/notifications", STAFF, expected=403)
    check(request(ORDER, "/api/me", STAFF)["role"] == "EMPLOYEE", "Staff role is missing")
    first_meal = request(ORDER, "/api/menu", CLIENT)[0]
    line = {"menuId": first_meal["id"], "quantity": 2}
    request(ORDER, "/api/orders", CLIENT, "POST", {"items": []}, 400)
    request(ORDER, "/api/orders", CLIENT, "POST",
            {"items": [{"menuId": first_meal["id"], "quantity": 0}]}, 400)

    ready = create(line)
    ready_id = ready["id"]
    check(ready["status"] == "NEW", "Expected initial status NEW")
    check(ready["totalAmount"] == first_meal["price"] * 2, "Order total did not use menu price")
    check(ready["items"][0]["unitPrice"] == first_meal["price"], "Saved price does not match menu")
    request(ORDER, f"/api/orders/{ready_id}", OTHER_CLIENT, expected=404)
    check(all(order["id"] != ready_id for order in request(ORDER, "/api/orders", OTHER_CLIENT)),
          "Another customer's list contains the order")
    change(ready_id, "PREPARING", account=CLIENT, expected=403)
    change(ready_id, "READY", expected=409)
    check(change(ready_id, "PREPARING")["status"] == "PREPARING", "Order did not enter PREPARING")
    check(change(ready_id, "READY")["status"] == "READY", "Order did not enter READY")
    print(f"Ready order: {ready_id}", flush=True)

    cancelled_id = create(line)["id"]
    change(cancelled_id, "CANCELLED", " ", expected=400)
    check(request(ORDER, f"/api/orders/{cancelled_id}", CLIENT)["status"] == "NEW",
          "Blank cancellation changed the order")
    reason = "Закончились ингредиенты"
    cancelled = change(cancelled_id, "CANCELLED", reason)
    check(cancelled["status"] == "CANCELLED" and cancelled["cancellationReason"] == reason,
          "Cancellation reason was not saved")
    change(cancelled_id, "PREPARING", expected=409)
    print(f"Cancelled order: {cancelled_id}", flush=True)

    def received():
        all_notes = request(NOTIFICATION, "/api/notifications", CLIENT)
        notes = [note for note in all_notes if note["orderId"] in {ready_id, cancelled_id}]
        return notes if {note["orderId"] for note in notes} == {ready_id, cancelled_id} else None

    notes = wait_for("READY and CANCELLED notifications delivered by Kafka", received)
    check(len(notes) == 2, "A fresh order received more than one notification")
    messages = {note["orderId"]: note["message"] for note in notes}
    check("готов" in messages[ready_id] and reason in messages[cancelled_id],
          "Notification messages do not reflect the events")
    browser_notes = request(ORDER, "/api/notifications", CLIENT)
    check({note["eventId"] for note in notes} <= {note["eventId"] for note in browser_notes},
          "Browser gateway did not return the new notifications")
    check(all(note["orderId"] not in messages
              for note in request(NOTIFICATION, "/api/notifications", OTHER_CLIENT)),
          "Another customer can see the new notifications")

    check(change(ready_id, "COMPLETED")["status"] == "COMPLETED", "Ready order could not be handed out")
    print("Kafka delivered both events, role and ownership checks passed, and the ready order was handed out.",
          flush=True)


if __name__ == "__main__":
    try:
        main()
    except (AssertionError, OSError, ValueError) as exc:
        sys.exit(f"Smoke test failed: {exc}")
