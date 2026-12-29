"""Breaks Skyflow on Kubernetes on purpose, while customers keep searching and booking (Phase 12).

    ./k8s/up.sh
    python3 tools/failover/kubernetes_test.py              everything (about 5 minutes)
    python3 tools/failover/kubernetes_test.py crash doors  only these parts

doors    only the right programs can reach the database and the gRPC port
crash    kill the leader: another takes over, and Kubernetes restarts it
freeze   a backend hangs but doesn't crash: Kubernetes notices and restarts it
update   replace every backend and website copy: no customer gets an error
broken   release a version that can't start: the old copies keep working, then undo it
data     delete the database's pod: the bookings are still there

Removes the bookings it made. Exit code 1 = something failed.
"""
import json
import re
import sys
import time

import failover_test as base
from failover_test import Customer, book, check, cleanup, flight, run, wait_for

base.SITE = "http://localhost:3100"
NODE = "k3d-skyflow-server-0"  # the Docker container that is our whole cluster
BACKENDS = ["backend-0", "backend-1", "backend-2"]


def kube(*command):
    return run("kubectl", "--context", "k3d-skyflow", "-n", "skyflow", *command)


def sql(query):
    return kube("exec", "postgres-0", "--", "psql", "-U", "skyflow", "-d", "skyflow", "-qtAc", query).strip()


base.sql = sql


def pod(name):
    """Empty when it doesn't exist: that's normal for a moment, while Kubernetes replaces it."""
    found = kube("get", "pod", name, "--ignore-not-found", "-o", "json").strip()
    return json.loads(found) if found else {"metadata": {"uid": None}, "status": {}}


def is_ready(name):
    return any(c["type"] == "Ready" and c["status"] == "True" for c in pod(name)["status"].get("conditions", []))


def restarts(name):
    # A brand-new pod has no container yet, so no restarts either
    return sum(c["restartCount"] for c in pod(name)["status"].get("containerStatuses", []))


def leader():
    """The latest "I am the leader now", by time."""
    wins = [(when, name) for name in BACKENDS for when in re.findall(
        r"^(\S+) .*I am the leader now", kube("logs", name, "-c", "backend", "--timestamps"), re.MULTILINE)]
    return max(wins)[1] if wins else None


def signal(name, what):
    """STOP freezes a program, KILL ends it at once. Has to come from outside the pod."""
    container = pod(name)["status"]["containerStatuses"][0]["containerID"].split("//")[1]
    pid = run("docker", "exec", NODE, "crictl", "inspect", "--output", "go-template",
              "--template", "{{.info.pid}}", container).strip()
    run("docker", "exec", NODE, "kill", f"-{what}", pid)


class Customers:
    """Three customers at once. "with Customers(...)" checks afterwards how they were treated."""

    def __init__(self, bookings_may_fail):
        self.bookings_may_fail = bookings_may_fail

    def __enter__(self):
        flight_id = flight()["id"]
        self.all = [Customer(flight_id, book_every=30) for _ in range(3)]
        for customer in self.all:
            customer.start()
        time.sleep(1)

    def __exit__(self, failure, *_):
        for customer in self.all:
            customer.active = False
        for customer in self.all:
            customer.join()
        times = [t for c in self.all for t in c.times]
        errors = [e for c in self.all for e in c.errors]
        print(f"     customers: {len(times)} requests, {sum(c.bookings for c in self.all)} bookings, "
              f"{len(errors)} failed, {sum(t > 1 for t in times)} slower than 1 s, slowest {max(times):.1f} s {errors[:3]}")
        if failure is None:
            check("no search failed", not any(e.startswith("search") for e in errors))
            check(f"at most {self.bookings_may_fail} bookings failed", len(errors) <= self.bookings_may_fail)


def everything_ready():
    for part in ["statefulset/backend", "deployment/frontend"]:
        kube("rollout", "status", part, "--timeout=4m")


def doors():
    def reaches(who, where, port):
        answer = kube("exec", who, "--", "sh", "-c", f"nc -z -w 2 {where} {port} && echo open || echo closed")
        return answer.strip().endswith("open")

    check("the website reaches the backend", reaches("deploy/frontend", "backend", 8080))
    check("the website can't reach gRPC", not reaches("deploy/frontend", "backend", 9090))
    check("the website can't reach the database", not reaches("deploy/frontend", "postgres", 5432))
    check("the email service reaches gRPC", reaches("deploy/email-service", "backend", 9090))
    check("the email service can't reach the database", not reaches("deploy/email-service", "postgres", 5432))


def crash():
    old = wait_for("there is a leader", leader, 30)
    before = restarts(old)
    print(f"     leader: {old}")
    with Customers(bookings_may_fail=3):  # a booking INSIDE the killed copy is never sent twice: 1 per customer can fail
        signal(old, "KILL")
        wait_for("another copy is the leader", lambda: leader() not in (None, old), 20)
        wait_for(f"Kubernetes restarted {old}, and it's ready", lambda: restarts(old) > before and is_ready(old), 90)


def freeze():
    name = next(b for b in BACKENDS if b != leader())
    before = restarts(name)
    with Customers(bookings_may_fail=3):
        signal(name, "STOP")
        wait_for(f"{name} is frozen: it gets no new customers", lambda: not is_ready(name), 20)
        wait_for("Kubernetes restarted it, and it's ready", lambda: restarts(name) > before and is_ready(name), 120)


def update():
    with Customers(bookings_may_fail=0):
        kube("rollout", "restart", "statefulset/backend", "deployment/frontend")
        start = time.time()
        everything_ready()
        print(f"  ok: every copy was replaced ({time.time() - start:.0f} s)")


def broken():
    with Customers(bookings_may_fail=0):
        kube("set", "env", "statefulset/backend", "SPRING_DATASOURCE_URL=jdbc:postgresql://nowhere:5432/skyflow")
        wait_for("the first new copy can't start", lambda: restarts("backend-2") > 0, 90)
        check("the update stopped there: the other two still work", is_ready("backend-0") and is_ready("backend-1"))
        kube("rollout", "undo", "statefulset/backend")
        everything_ready()
        check("undone: all three work again", all(is_ready(name) for name in BACKENDS))


def data():
    reference = book(flight()["id"])
    old = pod("postgres-0")["metadata"]["uid"]
    kube("delete", "pod", "postgres-0")
    wait_for("Kubernetes made a new database pod",
             lambda: pod("postgres-0")["metadata"]["uid"] != old and is_ready("postgres-0"), 60)
    check("the booking is still there", sql(f"SELECT count(*) FROM bookings WHERE reference = '{reference}'") == "1")

    def can_book():
        try:
            return book(flight()["id"])
        except OSError:
            return None
    wait_for("booking works again", can_book, 30)


PARTS = {f.__name__: f for f in [doors, crash, freeze, update, broken, data]}

if __name__ == "__main__":
    chosen = sys.argv[1:] or list(PARTS)
    unknown = [name for name in chosen if name not in PARTS]
    if unknown:
        sys.exit(f"Unknown: {unknown}. Choose from {list(PARTS)}")
    everything_ready()
    for name in chosen:
        print(name)
        cleanup()
        try:
            PARTS[name]()
        finally:
            cleanup()
    print("Everything survived.")
