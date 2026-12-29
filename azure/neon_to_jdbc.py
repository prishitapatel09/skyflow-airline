"""Reads Neon's address (postgresql://user:password@host/name?...) from stdin and prints what Java
needs, one per line: the address, the user and the password.

- "-pooler" is dropped: Flyway needs a direct connection to lock the database while it updates tables.
- verify-full = encrypted, and Java checks that it's really Neon's server (not only "encrypted").
"""
import sys
from urllib.parse import unquote, urlsplit

url = urlsplit(sys.stdin.read().strip().strip("'\""))
if url.scheme not in ("postgresql", "postgres") or not (url.hostname and url.username and url.password and url.path[1:]):
    sys.exit("That isn't a Neon address. It looks like postgresql://user:password@host/name")
first, dot, rest = url.hostname.partition(".")
host = first.removesuffix("-pooler") + dot + rest
print(f"jdbc:postgresql://{host}:{url.port or 5432}{url.path}"
      "?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory")
print(unquote(url.username))
print(unquote(url.password))
