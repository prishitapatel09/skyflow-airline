"""Kills parts of the running app on purpose, and checks that customers don't notice (Phase 11).

    docker compose up --build -d
    python3 tools/failover/failover_test.py

1. Kill the leader while a customer keeps searching and booking: a new leader takes over,
   the background jobs go on, and the killed copy comes back as a follower.
2. Stop the email service: emails wait in RabbitMQ and arrive once it's back.

Needs only Python and Docker. It removes the bookings it made. Exit code 1 = something failed.
"""
import json
import re
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import date, datetime, timedelta

SITE = "http://localhost:3000"
INBOX = "http://localhost:8025"
BACKENDS = ["backend-1", "backend-2", "backend-3"]
EMAIL = "failover-test@example.com"  # marks this script's bookings


def run(*command):
    done = subprocess.run(command, capture_output=True, text=True)
    if done.returncode != 0:
        sys.exit(f"FAILED: {' '.join(command)}\n{done.stderr}")
    return done.stdout + done.stderr


def sql(query):
    return run("docker", "exec", "skyflow-db", "psql", "-U", "skyflow", "-d", "skyflow", "-qtAc", query).strip()


def call(method, url, body=None):
    request = urllib.request.Request(url, method=method, headers={"Content-Type": "application/json"},
                                     data=json.dumps(body).encode() if body else None)
    with urllib.request.urlopen(request, timeout=10) as response:
        return json.load(response)


def wait_for(what, check, seconds):
    start = time.time()
    while time.time() - start < seconds:
        result = check()
        if result:
            print(f"  ok: {what} ({time.time() - start:.1f} s)")
            return result
        time.sleep(0.1)
    sys.exit(f"FAILED: {what}: not within {seconds} s")


def check(what, good):
    if not good:
        sys.exit(f"FAILED: {what}")
    print(f"  ok: {what}")


def latest_win():
    """The latest "I am the leader now" in the logs. Latest by TIME, not by term: terms start
    again at 1 when all copies restart, and the logs still have the lines from before."""
    wins = [(when, int(term), name) for name in BACKENDS
            for when, term in re.findall(r"^(\S+) .*I am the leader now \(term (\d+)\)",
                                         run("docker", "logs", "--timestamps", f"skyflow-{name}"), re.MULTILINE)]
    return max(wins) if wins else ("", 0, None)


def leader_and_term():
    return latest_win()[1:]


def seconds_between(earlier, later):
    """Both from Docker's own clock, like 2026-12-27T04:30:20.440123456Z"""
    def parse(when):
        return datetime.fromisoformat(when[:26].rstrip("Z") + "+00:00")
    return (parse(later) - parse(earlier)).total_seconds()


def flight():
    """The emptiest flight of a week. The tests book dozens of seats, and a sold-out flight would
    look like a failure."""
    days = [date.today() + timedelta(days=14 + n) for n in range(7)]
    flights = [f for day in days for f in call("GET", f"{SITE}/api/flights?from=SEA&to=BOS&date={day}")]
    return max(flights, key=lambda f: f["availableSeats"])


def book(flight_id):
    return call("POST", f"{SITE}/api/bookings", {
        "flightId": flight_id, "contactEmail": EMAIL,
        "passengers": [{"firstName": "Maya", "lastName": "Shah", "dateOfBirth": "1998-04-12"}]})["reference"]


def request_email(reference):
    """The note a real payment would leave behind (no Stripe keys needed here)."""
    sql(f"INSERT INTO email_outbox (booking_id, kind, created_at) "
        f"SELECT id, 'BOOKING_CONFIRMED', now() FROM bookings WHERE reference = '{reference}'")


def emails(reference):
    return call("GET", f"{INBOX}/api/v1/search?query=%22{reference}%22")["messages_count"]


class Customer(threading.Thread):
    """Searches about 10 times a second and books every 10th time, whatever happens."""

    def __init__(self, flight_id, book_every=10):
        super().__init__(daemon=True)
        self.book_every = book_every
        self.flight_id, self.active, self.times, self.errors, self.bookings = flight_id, True, [], [], 0

    def run(self):
        while self.active:
            start = time.time()
            what = "search"
            try:
                if len(self.times) % self.book_every == self.book_every - 1:
                    what = "booking"
                    book(self.flight_id)
                    self.bookings += 1
                else:
                    call("GET", f"{SITE}/api/flights/{self.flight_id}")
            except urllib.error.HTTPError as error:
                # The start of the answer shows who sent it: nginx, the front door or the backend
                self.errors.append(f"{what}: {error}: {error.read(200).decode(errors='replace')}")
            except OSError as error:
                self.errors.append(f"{what}: {error}")
            self.times.append(time.time() - start)
            time.sleep(0.1)


def cleanup():
    mine = f"SELECT id FROM bookings WHERE contact_email = '{EMAIL}'"
    # Give the seats back first, then forget the bookings
    sql(f"""BEGIN;
        UPDATE flights f SET available_seats = available_seats + b.seats
          FROM (SELECT flight_id, sum(passenger_count) seats FROM bookings
                WHERE contact_email = '{EMAIL}' AND status = 'HELD' GROUP BY flight_id) b
          WHERE f.id = b.flight_id;
        DELETE FROM email_outbox WHERE booking_id IN ({mine});
        DELETE FROM bookings WHERE contact_email = '{EMAIL}';
        COMMIT;""")


def kill_the_leader():
    print("1. Kill the leader")
    wait_for("there is a leader", lambda: leader_and_term()[1], 30)
    term, old = leader_and_term()
    print(f"     leader: {old}, term {term}")
    flight_id = flight()["id"]
    seats = f"SELECT available_seats FROM flights WHERE id = {flight_id}"
    seats_before = int(sql(seats))
    unpaid = book(flight_id)
    waiting = book(flight_id)
    started = str(int(time.time()))
    customer = Customer(flight_id)
    customer.start()
    time.sleep(2)

    run("docker", "kill", f"skyflow-{old}")
    request_email(waiting)  # only a leader passes this on
    sql(f"UPDATE bookings SET hold_expires_at = now() - interval '1 minute' WHERE reference = '{unpaid}'")
    wait_for("another copy is the leader", lambda: leader_and_term() != (term, old), 20)
    won_at, new_term, new = latest_win()
    died_at = run("docker", "inspect", f"skyflow-{old}", "--format", "{{.State.FinishedAt}}").strip()
    print(f"     leader: {new}, term {new_term}, {seconds_between(died_at, won_at):.1f} s after the old one died")
    wait_for("the new leader passed on the waiting email, and it arrived", lambda: emails(waiting) == 1, 20)

    restarted = str(int(time.time()))  # only look at log lines from now on
    run("docker", "start", f"skyflow-{old}")
    wait_for(f"{old} is back and follows {new}", lambda: re.search(
        rf"{old}: following {new} \(term {new_term}\)", run("docker", "logs", "--since", restarted, f"skyflow-{old}")), 40)
    wait_for("the new leader released the unpaid seats", lambda: sql(
        f"SELECT status FROM bookings WHERE reference = '{unpaid}'") == "EXPIRED", 45)

    customer.active = False
    customer.join()
    print(f"     customer: {len(customer.times)} requests, {customer.bookings} bookings, "
          f"{len(customer.errors)} failed, slowest {max(customer.times):.2f} s {customer.errors[:3]}")
    if customer.errors:
        print("     nginx says: " + "\n       ".join(re.findall(
            r"\[error\].*", run("docker", "logs", "--since", started, "skyflow-frontend"))))
    # A request that was INSIDE the killed copy at that very moment can be lost: 1 is allowed
    check("the customer could keep searching and booking", len(customer.errors) <= 1 and customer.bookings > 3)
    check("still the same leader", leader_and_term() == (new_term, new))
    held = int(sql(f"SELECT coalesce(sum(passenger_count), 0) FROM bookings WHERE flight_id = {flight_id} "
                   f"AND status = 'HELD' AND contact_email = '{EMAIL}'"))
    # The unpaid seat must be back exactly once: not lost, and not given back twice
    check(f"every seat is accounted for ({seats_before} before = {held} held + {sql(seats)} left)",
          seats_before == held + int(sql(seats)))


def stop_the_email_service():
    print("2. Stop the email service")
    run("docker", "stop", "skyflow-email-service")
    reference = book(flight()["id"])
    check("booking still works", reference)
    request_email(reference)
    wait_for("the email is waiting in RabbitMQ", lambda: re.search(
        r"skyflow\.email\.send\s+1", run("docker", "exec", "skyflow-rabbitmq", "rabbitmqctl", "-q", "list_queues")), 15)
    check("nothing was sent yet", emails(reference) == 0)
    run("docker", "start", "skyflow-email-service")
    wait_for("the email arrived once the service was back", lambda: emails(reference) >= 1, 30)
    time.sleep(2)
    check("exactly one email", emails(reference) == 1)


if __name__ == "__main__":
    cleanup()
    try:
        kill_the_leader()
        stop_the_email_service()
    finally:
        cleanup()
    print("Everything survived.")
