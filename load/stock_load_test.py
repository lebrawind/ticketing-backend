"""Concurrent booking load test for ticketing-backend.

Usage (run with any Python 3.11+ env with httpx installed):
  python load/stock_load_test.py --base http://localhost:8009 \
      --requests 1000 --concurrency 200 --quota 100

Creating venues and sessions needs an admin: start the backend with ADMIN_EMAIL / ADMIN_PASSWORD
set and export the same two variables here (or pass --admin-email / --admin-password).
"""

from __future__ import annotations

import argparse
import asyncio
import os
import statistics
import time
import uuid
from datetime import datetime, timedelta

import httpx


def login(client: httpx.Client, email: str, password: str) -> str:
    r = client.post("/api/v1/auth/login", json={"email": email, "password": password})
    r.raise_for_status()
    return r.json()["token"]


def setup(base: str, quota: int, admin_email: str, admin_password: str) -> tuple[str, int, int, int]:
    """Create the venue/session/ticket type as admin, then register an ordinary buyer."""
    email = f"load-{uuid.uuid4().hex[:8]}@example.com"
    password = "Passw0rd!"
    with httpx.Client(base_url=base, timeout=20) as client:
        r = client.post("/api/v1/auth/register", json={
            "firstName": "Load", "lastName": "Test", "email": email,
            "password": password, "city": "Beijing",
        })
        r.raise_for_status()
        token = login(client, email, password)
        headers = {"Authorization": f"Bearer {login(client, admin_email, admin_password)}"}

        r = client.post("/api/v1/venues", headers=headers, json={
            "name": f"Load Venue {uuid.uuid4().hex[:4]}", "city": "Beijing",
            "address": "Load Road", "capacity": quota,
        })
        r.raise_for_status()
        venue_id = r.json()["id"]

        start = (datetime.now() + timedelta(days=3)).replace(microsecond=0)
        r = client.post("/api/v1/sessions", headers=headers, json={
            "venueId": venue_id, "title": "Load Show",
            "startTime": start.isoformat(),
            "endTime": (start + timedelta(hours=2)).isoformat(),
            "totalQuota": quota,
        })
        r.raise_for_status()
        session_id = r.json()["id"]

        r = client.post(f"/api/v1/sessions/{session_id}/ticket-types", headers=headers, json={
            "name": "Standard", "price": 100.0, "quota": quota,
            "saleStart": None, "saleEnd": None,
        })
        r.raise_for_status()
        ticket_type_id = r.json()["id"]

    return token, session_id, ticket_type_id, quota


async def run(args: argparse.Namespace):
    token, session_id, ticket_type_id, quota = setup(args.base, args.quota, args.admin_email, args.admin_password)
    headers = {"Authorization": f"Bearer {token}"}
    semaphore = asyncio.Semaphore(args.concurrency)
    statuses: dict[int, int] = {}
    latencies: list[float] = []

    async with httpx.AsyncClient(
        base_url=args.base,
        timeout=30,
        limits=httpx.Limits(max_connections=args.concurrency, max_keepalive_connections=args.concurrency),
    ) as client:
        async def book(i: int):
            await semaphore.acquire()
            t0 = time.perf_counter()
            try:
                r = await client.post(
                    "/api/v1/bookings",
                    headers={**headers, "Idempotency-Key": f"load-{uuid.uuid4()}"},
                    json={"sessionId": session_id, "ticketTypeId": ticket_type_id,
                          "seatId": None, "quantity": 1},
                )
                elapsed = (time.perf_counter() - t0) * 1000
                statuses[r.status_code] = statuses.get(r.status_code, 0) + 1
                latencies.append(elapsed)
            except Exception as exc:
                statuses[0] = statuses.get(0, 0) + 1
                print(f"request {i} error: {exc}")
            finally:
                semaphore.release()

        started = time.perf_counter()
        await asyncio.gather(*(book(i) for i in range(args.requests)))
        total_s = time.perf_counter() - started

    latencies.sort()
    def pct(p: int) -> float:
        if not latencies:
            return 0.0
        idx = min(len(latencies) - 1, max(0, int(len(latencies) * p / 100) - 1))
        return latencies[idx]

    with httpx.Client(base_url=args.base, timeout=20) as client:
        session = client.get(f"/api/v1/sessions/{session_id}", headers=headers).json()
        ticket_types = client.get(f"/api/v1/sessions/{session_id}/ticket-types", headers=headers).json()

    success = statuses.get(200, 0)
    print("=== load test result ===")
    print(f"requests={args.requests} concurrency={args.concurrency} quota={quota}")
    print(f"total_time={total_s:.2f}s throughput={args.requests / total_s:.1f} req/s")
    print(f"statuses={statuses}")
    print(f"latency ms: p50={pct(50):.1f} p95={pct(95):.1f} p99={pct(99):.1f} max={latencies[-1] if latencies else 0:.1f}")
    print(f"session.availableQuota={session['availableQuota']} ticket.remaining={ticket_types[0]['remaining']}")
    print(f"success={success} expected={quota} oversell={max(0, success - quota)}")
    assert success == quota, f"expected exactly {quota} successful bookings, got {success}"
    assert session["availableQuota"] == 0
    assert ticket_types[0]["remaining"] == 0
    print("PASS: no oversell, stock is zero")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="http://localhost:8009")
    parser.add_argument("--requests", type=int, default=1000)
    parser.add_argument("--concurrency", type=int, default=200)
    parser.add_argument("--quota", type=int, default=100)
    parser.add_argument("--admin-email", default=os.environ.get("ADMIN_EMAIL", ""))
    parser.add_argument("--admin-password", default=os.environ.get("ADMIN_PASSWORD", ""))
    asyncio.run(run(parser.parse_args()))