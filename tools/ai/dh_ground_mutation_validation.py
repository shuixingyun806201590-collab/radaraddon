"""Structural validation for the FAR-MESH Java probe's key=value records."""


def target_rows(group):
    return (group, "VOID1") if group == "VOID" else (group,)


def parse_row(output, label):
    rows = [row.split() for row in output.splitlines() if row.split()[:1] == [label]]
    if len(rows) != 1:
        raise ValueError(f"{label}: expected one row, found {len(rows)}")
    values = {}
    for token in rows[0][1:]:
        key, sep, val = token.partition("=")
        if not sep or not key or not val or key in values or key == "error":
            raise ValueError(f"{label}: invalid field {token!r}")
        values[key] = val
    if not values:
        raise ValueError(f"{label}: empty row")
    return values


def validate_output(baseline, candidate, labels):
    if not isinstance(candidate, str) or candidate.startswith("COMPILE") or "\nRUN " in candidate:
        return "compiler/runtime failure or missing output"
    try:
        for label in labels:
            expected = parse_row(baseline, label)
            got = parse_row(candidate, label)
            missing = expected.keys() - got.keys()
            if missing:
                return f"{label}: missing fields {', '.join(sorted(missing))}"
    except ValueError as exc:
        return str(exc)
    return None


def self_test():
    a = "FINE roundTrip=0 flags=0 shared=true\nVOID empty=false\nVOID1 empty=false\n"
    tests = [
        ("same row", a, a, ("FINE",), True),
        ("real changed value", a, "FINE roundTrip=1 flags=0 shared=true", ("FINE",), True),
        ("different order", a, "FINE shared=true flags=0 roundTrip=1", ("FINE",), True),
        ("missing row", a, "SPLIT bad=0", ("FINE",), False),
        ("missing field", a, "FINE flags=0 shared=true", ("FINE",), False),
        ("duplicate row", a, a+a, ("FINE",), False),
        ("duplicate key", a, "FINE roundTrip=0 flags=0 flags=1 shared=true", ("FINE",), False),
        ("empty value", a, "FINE roundTrip= flags=0 shared=true", ("FINE",), False),
        ("exception row", a, "FINE error=exception", ("FINE",), False),
        ("compile error", a, "COMPILE failed", ("FINE",), False),
        ("timeout", a, "\nRUN timeout", ("FINE",), False),
        ("missing JDK", a, None, ("FINE",), False),
        ("secondary row", a, "VOID empty=false", target_rows("VOID"), False),
        ("both VOID rows", a, "VOID empty=true\nVOID1 empty=false", target_rows("VOID"), True),
        ("unrelated row ignored", a, "OTHER malformed\nFINE roundTrip=1 flags=0 shared=true", ("FINE",), True),
    ]
    for name, baseline, candidate, labels, valid in tests:
        assert (validate_output(baseline, candidate, labels) is None) == valid, name
        print("PASS", name)
    print(f"PASS {len(tests)} structural validation cases")


if __name__ == "__main__":
    self_test()
