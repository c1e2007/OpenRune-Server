# Parties.FracturedArchive.js Spec

## Purpose
Manages the in-memory data structures and lifecycle for raid parties formed in the lobby at the Grouping Board: leader roles, member ordering, applicant queues, rejection blocks, preferred team sizes, raid modes, and party dissolution.

- **Source File**: `server/plugins/minigames/tfa/Parties.FracturedArchive.js` (lines 1–147)

---

## Constants & Enumerations

### User Rights in Party Details (`RIGHTS`, `Parties.FracturedArchive.js:16`)
- `CAN_APPLY = 0`: Player is not a member, has not applied, party is open.
- `MEMBER = 1`: Player is an accepted member (non-leader).
- `LEADER = 2`: Player is the party creator / current party leader.
- `APPLICANT = 3`: Player has an active pending application to this party.
- `CANNOT_APPLY = 4`: Player is rejected/blocked, or party is full (`MAX_PARTY_SIZE = 8`), or party is already in an active raid.

### Game Modes (`MODE`, `Parties.FracturedArchive.js:18`)
- `NORMAL = 0`: Standard raid mode.
- `PRACTICE = 1`: Practice mode (defined in client enum 6051).

### Capacity Limits
- `APPLICANT_ROWS = 7`: Maximum simultaneous pending applicants per party (`Parties.FracturedArchive.js:20`).
- `MAX_PARTY_SIZE = 8`: Maximum members per party (`Shared.MAX_PARTY_SIZE`, `Shared.FracturedArchive.js:231`).
- `LIST_ROWS = 45`: Maximum parties listed on the Grouping Board (`Shared.LIST_ROWS`, `Shared.FracturedArchive.js:234`).

---

## Party Object Model (`Party`, `Parties.FracturedArchive.js:25-122`)

### Default Properties on Creation
- `id`: Incremental integer starting at 1 (`Parties.FracturedArchive.js:23, 27`).
- `controller`: `0x2000000 + id` (assigned to `tfa_mycontroller` varp) (`Parties.FracturedArchive.js:29`).
- `members`: Array initialized with `[leader]` (`Parties.FracturedArchive.js:30`).
- `applicants`: Empty array `[]` (`Parties.FracturedArchive.js:31`).
- `blocked`: Set of blocked player usernames `new Set()` (`Parties.FracturedArchive.js:32`).
- `preferredSize`: Default `4` (`Parties.FracturedArchive.js:34`).
- `preferredCompletions`: Default `0` (`Parties.FracturedArchive.js:35`).
- `mode`: Default `MODE.NORMAL` (0) (`Parties.FracturedArchive.js:36`).
- `spectating`: Default `true` (`Parties.FracturedArchive.js:38`).
- `createdCycle`: Server game cycle timestamp on creation (`Parties.FracturedArchive.js:39`).
- `raid`: `null` (populated when the party enters the raid) (`Parties.FracturedArchive.js:40`).

---

## Lifecycle & State Transitions

1. **Party Creation (`create(leader)`, `Parties.FracturedArchive.js:139-141`)**:
   - If player is already in a party, returns existing party. Otherwise instantiates a new `Party(leader)`.
2. **Applying (`apply(player)`, `Parties.FracturedArchive.js:73-78`)**:
   - Requires `rightsOf(player) === RIGHTS.CAN_APPLY` and `applicants.length < 7`.
   - Withdraws player from any other party's applicant list.
   - Adds player to `this.applicants`.
3. **Accepting Applicant (`accept(applicant)`, `Parties.FracturedArchive.js:84-89`)**:
   - Requires applicant to be in `this.applicants`, `!this.isFull()`, and `!partyOf(applicant)`.
   - Removes from `this.applicants`, appends to `this.members`.
4. **Rejecting Applicant (`reject(applicant)`, `Parties.FracturedArchive.js:91-94`)**:
   - Removes from `this.applicants`.
   - Adds username to `this.blocked` (blocks subsequent applications).
5. **Reordering Members (`move(index, by)`, `Parties.FracturedArchive.js:97-102`)**:
   - Moves member at `index` by `by` (+1 down, -1 up).
   - Only permitted for indices `> 0` (the leader at index 0 cannot be reordered this way).
6. **Removing Member (`remove(player)`, `Parties.FracturedArchive.js:105-109`)**:
   - Removes player from `this.members` and `this.applicants`.
   - If members remain, member at index 0 becomes the new leader.
   - If members list reaches 0 and no active raid is underway, disposes the party.
7. **Disbanding (`disband()`, `Parties.FracturedArchive.js:111-117`)**:
   - Clears `members` and `applicants`, deletes from `parties` map.

---

## Completeness
**Complete**: Full party lifecycle, validation, access rights, reordering, and state container implementation.
