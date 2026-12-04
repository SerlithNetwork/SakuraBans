# Untraced bugs from the second comparison run

Found by the bots on 2026-12-04 (`reports/comparison-results-sakurabans-2.md`, section 4). None is
a difference from LiteBans. None has been traced to its cause yet, and none is fixed. Each entry
has the commands to reproduce it by hand.

The examples assume two accounts, `Target` and `TargetAlt`, that joined from the same address
(127.0.0.15 in the run), and a staff account with `sakurabans.*`.

## 1. The privacy export leaves out the allow-list entry of the player's address

```
/sb allow add Target trusted
/sb allow add 127.0.0.15 shared house
/sb privacy export Target
```

Open the file named in the reply (`plugins/SakuraBans/exports/player-<uuid>-<time>.json`).
**Seen:** `allowList` holds one entry (the player's). **Expected:** the entry of its address too.
Clean up with `/sb allow remove Target` and `/sb allow remove 127.0.0.15`.

## 2. An RCON command with `--sender` prints nothing in that server's console

Over RCON (not typed into the console):

```
ban Target --sender Admin -r sender test
```

**Seen:** staff, players and the other servers' consoles get the notice; the console of the
server that received the RCON command prints nothing at all. **Expected:** the notice line, as
for a plain RCON `ban Target -r x`. Typed into the real console, the same command prints its
reply.

## 3. A kick is listed as "permanent"

```
/kick Target -r Misbehaving
/history Target
/sb info <id of the kick>
```

**Seen:** `#104 ● kick Target by Admin (permanent, 04 Dec 2026 02:49): Misbehaving`, and the
audit line of the kick says `KICK <uuid> global permanent ...`. **Expected:** no duration for a
kick. (The ● is the "instant" marker, not the "active" one; they differ only in colour.)

## 4. `/alts` refuses a range

```
/alts 127.0.0.14/31
/alts 127.0.0.*
```

**Seen:** `127.0.0.14/31 is not a player.` **Expected:** either the accounts seen in the range, or
the docs stop listing `/alts` among the commands that take ranges.

## 5. Address texts

```
/ban 10.0.0.0/8 -r wide
/ban 10.20.*.* -r wildcard
/tempban 2001:db8::1 1h -r v6
/checkban 2001:db8::1
```

Read the notices as a staff member **without** `sakurabans.viewips`, and the replies as one with it.
**Seen:**
- the /8 is censored as `10.0.*.*/8` (two octets of a /8 shown);
- the wildcard is echoed back as `10.20.0.0/16`, not as typed;
- the IPv6 address is printed uncompressed (`2001:db8:0:0:0:0:0:1`) and censored as `2001:db8:*`.

Clean up with `/unban 10.0.0.0/8`, `/unban 10.20.*.*`, `/unban 2001:db8::1`.

## 6. A typed address is echoed in full to staff without `viewips`

As a staff member with `sakurabans.ban.check` and `sakurabans.list.history` but without
`sakurabans.viewips`:

```
/checkban 127.0.0.15
/history 127.0.0.15
```

**Seen:** headers `127.0.0.15 has nothing active.` and `History of 127.0.0.15 (3, page 1/1)`, while
the entries below are censored (`Target (127.0.*.*)`). Undecided whether this is a bug: the staff
member typed the address themselves.

## 7. A scope with a category that doesn't exist is accepted

```
/ban Target -d 1d -r test
/sb edit <id> scope category:nosuch
/sb info <id>
```

**Seen:** `Changed #<id>: now category nosuch.`, and `sb_scopes` gains a row. **Expected:** a
refusal or a warning. Clean up with `/unban Target`.

## 8. Trailing space when a revoke has no reason

```
/ban Target -r x
/unban Target
/sb info <id>
/sb audit
```

**Seen:** `Ended: revoked (04 Dec 2026 03:01, Admin) ` and `... revoke by Admin (in-game) `, each
ending in a space.

## 9. `/sb delete <id> --confirm` only prompts on the first call

```
/ban Target -r x
/sb delete <id> --confirm
/sb delete <id> --confirm
```

**Seen:** the first call answers `This deletes #<id> ... Run it again with --confirm within 30
seconds.`; only the second deletes. **Expected:** undecided: either `--confirm` on the first call
is enough, or the prompt says to run it a second time.

## 10. A quiet ban and the alts notice (closed)

Decided on 2026-12-04: the alts-on-join notice is a server event and is not affected by `-s`,
`--hide` or `--quiet`. Listed only because the bots reported it.
