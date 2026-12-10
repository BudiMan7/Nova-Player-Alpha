#!/usr/bin/env python3
"""Checks the Room layer without Room: builds the SQLite schema from Entities.kt, then runs every
@Query of Daos.kt against it (with foreign keys on, like Room does).

What it proves: every query is valid SQLite for these tables, every :parameter has a matching
function parameter, the result columns cover the fields of the return type (Room fails the build
otherwise), and deleting a playlist removes its items.
What it does NOT prove: that Room's code generator accepts the annotations. Only the Gradle build
shows that.

usage: python3 -I tools/verify_room_sql.py <Entities.kt> <Daos.kt>
"""
import re
import sqlite3
import sys

SQL_TYPES = {"Long": "INTEGER", "Int": "INTEGER", "Boolean": "INTEGER", "String": "TEXT", "Double": "REAL", "Float": "REAL"}
SAMPLE = {"Long": 1, "Int": 5, "String": "x", "Boolean": 1}
errors = []


def fail(msg):
    errors.append(msg)
    print("FAIL:", msg)


def parse_fields(body):
    fields = []
    for raw in re.split(r",\s*(?=(?:@\w+(?:\([^)]*\))?\s+)*val\s)", body.strip().rstrip(",")):
        m = re.search(r"((?:@\w+(?:\([^)]*\))?\s+)*)val\s+(\w+):\s*([A-Za-z]+)(\?)?", raw)
        if not m:
            continue
        ann, name, typ, nullable = m.groups()
        fields.append({"name": name, "type": typ, "null": bool(nullable),
                       "pk": "@PrimaryKey" in ann, "auto": "autoGenerate = true" in ann})
    return fields


def parse_entities(text):
    entities, rows = {}, {}
    for m in re.finditer(r"@Entity\((.*?)\)\s*\ndata class (\w+)\((.*?)\n\)", text, re.S):
        header, cls, body = m.groups()
        table = re.search(r'tableName\s*=\s*"(\w+)"', header).group(1)
        indices = re.findall(r'Index\("(\w+)"\)', header)
        fks = re.findall(r'ForeignKey\(entity\s*=\s*(\w+)::class,\s*parentColumns\s*=\s*\["(\w+)"\],\s*childColumns\s*=\s*\["(\w+)"\],\s*onDelete\s*=\s*ForeignKey\.CASCADE\)', header)
        entities[cls] = {"table": table, "fields": parse_fields(body), "indices": indices, "fks": fks}
    for m in re.finditer(r"^data class (\w+)\(([^\n]*)\)\s*$", text, re.M):
        cls, body = m.groups()
        if cls not in entities:
            rows[cls] = parse_fields(body)
    return entities, rows


def create_schema(conn, entities):
    for cls, e in entities.items():
        cols = []
        for f in e["fields"]:
            t = SQL_TYPES[f["type"]]
            if f["auto"]:
                cols.append(f"{f['name']} INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL")
            else:
                cols.append(f"{f['name']} {t}" + ("" if f["null"] else " NOT NULL"))
        pks = [f["name"] for f in e["fields"] if f["pk"] and not f["auto"]]
        if pks:
            cols.append(f"PRIMARY KEY({', '.join(pks)})")
        for parent, pcol, ccol in e["fks"]:
            cols.append(f"FOREIGN KEY({ccol}) REFERENCES {entities[parent]['table']}({pcol}) ON UPDATE NO ACTION ON DELETE CASCADE")
        conn.execute(f"CREATE TABLE {e['table']} ({', '.join(cols)})")
        for col in e["indices"]:
            conn.execute(f"CREATE INDEX index_{e['table']}_{col} ON {e['table']}({col})")


def sample_row(entity):
    return {f["name"]: (None if f["null"] and not f["pk"] else SAMPLE[f["type"]]) for f in entity["fields"]}


def seed(conn, entities):
    p = entities["PlaylistEntity"]; i = entities["PlaylistItemEntity"]; h = entities["HistoryEntity"]; s = entities["SafFolderEntity"]
    conn.execute("INSERT INTO playlists (id, name, createdAt) VALUES (1, 'x', 1)")
    for n in (1, 2):
        row = sample_row(i); row["id"] = n; row["sortOrder"] = n; row["videoId"] = f"v{n}"; row["playlistId"] = 1
        conn.execute(f"INSERT INTO playlist_items ({','.join(row)}) VALUES ({','.join('?' * len(row))})", list(row.values()))
    for table, ent in (("history", h), ("saf_folders", s)):
        row = sample_row(ent)
        conn.execute(f"INSERT INTO {table} ({','.join(row)}) VALUES ({','.join('?' * len(row))})", list(row.values()))


def main(entities_kt, daos_kt):
    entities, rows = parse_entities(open(entities_kt).read())
    expected = {"HistoryEntity", "PlaylistEntity", "PlaylistItemEntity", "SafFolderEntity"}
    if set(entities) != expected:
        fail(f"entities found {sorted(entities)}, expected {sorted(expected)}")
        return
    print(f"entities: {', '.join(e['table'] for e in entities.values())}; result rows: {', '.join(rows)}")
    conn = sqlite3.connect(":memory:")
    conn.execute("PRAGMA foreign_keys = ON")
    create_schema(conn, entities)
    seed(conn, entities)

    dao_text = open(daos_kt).read()
    queries = 0
    pattern = re.compile(r'@Query\(\s*"((?:[^"\\]|\\.)*)"\s*\)\s*(?:abstract\s+)?(suspend\s+)?fun\s+(\w+)\(([^)]*)\)\s*(?::\s*([^\n{=]+))?', re.S)
    for m in pattern.finditer(dao_text):
        sql, _, name, params_src, ret = m.groups()
        ret = (ret or "Unit").strip()
        params = dict(re.findall(r"(\w+):\s*(\w+)", params_src))
        used = set(re.findall(r":(\w+)", sql))
        for u in used:
            if u not in params:
                fail(f"{name}: query uses :{u} but the function has no such parameter")
        binds = {u: SAMPLE.get(params.get(u, "String"), "x") for u in used}
        try:
            cur = conn.execute(sql, binds)
        except sqlite3.Error as e:
            fail(f"{name}: {e}\n    {sql}")
            continue
        queries += 1
        is_select = sql.lstrip().upper().startswith("SELECT")
        if not is_select:
            continue
        cols = [d[0] for d in cur.description]
        inner = re.sub(r"^Flow<(.*)>$", r"\1", ret)
        inner = re.sub(r"^List<(.*)>$", r"\1", inner).rstrip("?")
        wanted = None
        for cls, e in entities.items():
            if cls == inner:
                wanted = [f["name"] for f in e["fields"]]
        if inner in rows:
            wanted = [f["name"] for f in rows[inner]]
        if wanted is not None:
            missing = [w for w in wanted if w not in cols]
            if missing:
                fail(f"{name}: result of {inner} lacks columns {missing} (query returns {cols})")
        elif inner in ("Int", "Long", "String", "Boolean"):
            if len(cols) != 1:
                fail(f"{name}: returns {inner} but the query has {len(cols)} columns")
        else:
            fail(f"{name}: unknown return type {ret!r}")
    print(f"queries executed: {queries}")
    if queries < 15:
        fail(f"only {queries} queries found; the parser probably missed some")

    # Room: Flow results and nullable single rows aside, deleting a playlist must remove its items.
    conn = sqlite3.connect(":memory:")  # the DELETE queries above already emptied the first one
    conn.execute("PRAGMA foreign_keys = ON")
    create_schema(conn, entities)
    seed(conn, entities)
    before = conn.execute("SELECT COUNT(*) FROM playlist_items").fetchone()[0]
    conn.execute("DELETE FROM playlists WHERE id = 1")
    after = conn.execute("SELECT COUNT(*) FROM playlist_items").fetchone()[0]
    if not (before == 2 and after == 0):
        fail(f"cascade delete: items before={before} after={after}")
    else:
        print("cascade delete: ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
    if errors:
        print(f"\n{len(errors)} problem(s)")
        sys.exit(1)
    print("room sql: ok")
