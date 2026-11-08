# Grouping.FracturedArchive.js Spec

## Purpose
Wires client interfaces and network packets for the Grouping Board (`tfa_grouping_board` (ID: `62767`)), including the party browser list (`tfa_partylist`, ID 977), party configuration and details screen (`tfa_partydetails`, ID 976), and the in-lobby HUD overlay (`tfa_lobby`, ID 975).

- **Source File**: `server/plugins/minigames/tfa/Grouping.FracturedArchive.js` (lines 1–349)

---

## Interfaces & Components

### Interfaces (`iface`)
- `tfa_lobby` (`975`): In-lobby party member overlay (`Grouping.FracturedArchive.js:41, 46`)
- `tfa_partylist` (`977`): Grouping Board active party browser list (`Grouping.FracturedArchive.js:110`)
- `tfa_partydetails` (`976`): Detailed party inspection and management screen (`Grouping.FracturedArchive.js:166`)

### Components (`component`)
- `tfa_lobby:names` (`component.LOBBY_NAMES`): Text display for 8 party members (`Grouping.FracturedArchive.js:51`)
- `tfa_partylist:contents` (`component.LIST_CONTENTS`): Top buttons on party list (`Grouping.FracturedArchive.js:117, 321`)
- `tfa_partylist:list` (`component.LIST_ROWS`): 45 clickable party rows (`Grouping.FracturedArchive.js:118, 322`)
- `tfa_partydetails:pausebuttons` (`component.DETAILS_BUTTONS`): Action buttons range 0..47 (`Grouping.FracturedArchive.js:178, 323`)

---

## Client Scripts & Formats

### Party List Row Script (`SCRIPT.PARTY_ROW = 10094`, `Grouping.FracturedArchive.js:115`)
- Invoked for each row index `0..44` (`Shared.LIST_ROWS = 45`).
- Argument String Format (`Grouping.FracturedArchive.js:99-103`):
  `"<name0>|<name1>|<name2>|<name3>|<name4>|<name5>|<name6>|<name7>|<membersCount>|<preferredSize>|<preferredCompletions>|<mode>|<ageTicks>"`
  - Mode: `"Normal"` or `"Practice"` (`Grouping.FracturedArchive.js:102`)
  - Names: Pipe-delimited list of member display names (empty string if slot vacant)

### Party Details Member Script (`SCRIPT.PARTY_MEMBER = 10053`, `Grouping.FracturedArchive.js:170`)
- Invoked for each member slot `0..7` (`MAX_PARTY_SIZE = 8`).
- Arguments: `(rights, memberDataString)`
- Format of `memberDataString` (`Grouping.FracturedArchive.js:153-159`):
  `"<displayName>|<combatLevel>|<attack>|<strength>|<ranged>|<magic>|<defence>|<hitpoints>|<prayer>|<completions>|0"`

### Party Details Applicant Script (`SCRIPT.PARTY_APPLICANT = 10058`, `Grouping.FracturedArchive.js:173`)
- Invoked for up to 7 applicants (`Parties.APPLICANT_ROWS = 7`).
- Arguments: `(applicantDataString)` using same format as `memberLine`.

### Party Details Footer Script (`SCRIPT.PARTY_FOOTER = 10060`, `Grouping.FracturedArchive.js:176-177`)
- Arguments: `(rights, preferredCompletions, mode, preferredSize, spectatingToggle (0 enabled, 1 disabled), currentTab (0 Members, 1 Applicants))`

---

## Button Mappings & Slot Actions

### Party List Header Buttons (`LIST_BUTTON`, `977:1`, `Grouping.FracturedArchive.js:21`)
- `REFRESH (0)`: Refreshes party list (`Grouping.FracturedArchive.js:136`).
- `MY_PARTY (1)`: Creates new party or opens existing party details (`Grouping.FracturedArchive.js:122-129`).
- `FILTER (2)`: Toggles Clan/Friends Only filter (varbit `tfa_lobby_friends_filter` = 16380) (`Grouping.FracturedArchive.js:130-134`).

### Party Details Buttons (`DETAILS_BUTTON`, `976:1`, `Grouping.FracturedArchive.js:23-28`)
- `BACK (0)`: Returns to Party List (`Grouping.FracturedArchive.js:267`).
- `REFRESH (1)`: Redraws details (`Grouping.FracturedArchive.js:314`).
- `UNBLOCK (2)`: Clears party's rejected/blocked set (`Grouping.FracturedArchive.js:274-275`).
- `SIZE (3)`: Opens integer input prompt for preferred party size (max 8) (`Grouping.FracturedArchive.js:277-280`).
- `COMPLETIONS (4)`: Opens integer input prompt for preferred completions (max 9999) (`Grouping.FracturedArchive.js:282-285`).
- `MODE (5)`: Toggles Normal/Practice mode.
- `PRIMARY (6)`: Context action based on viewer's rights (`Grouping.FracturedArchive.js:193-225`):
  - Leader: Disbands party (`disband()`).
  - Member: Leaves party (`leaveParty()`).
  - Applicant: Withdraws application (`withdraw()`).
  - Non-member: Applies to party (`apply()`).
- `MEMBERS_TAB (7)`: Switches active view tab to Members (0) (`Grouping.FracturedArchive.js:287`).
- `APPLICANTS_TAB (8)`: Switches active view tab to Applicants (1) (`Grouping.FracturedArchive.js:287`).
- `SPECTATING (9)`: Toggles spectating allowed (`Grouping.FracturedArchive.js:290`).
- `KICK_FIRST (10..17)`: Kick member at slot index `slot - 10` (`Grouping.FracturedArchive.js:292-302`).
- `MOVE_UP_FIRST (18..25)`: Moves member up 1 slot (`Grouping.FracturedArchive.js:304-306`).
- `MOVE_DOWN_FIRST (26..33)`: Moves member down 1 slot (`Grouping.FracturedArchive.js:304-306`).
- `ACCEPT_FIRST (34..40)`: Accepts applicant at slot index `slot - 34` (`Grouping.FracturedArchive.js:308`).
- `REJECT_FIRST (41..47)`: Rejects applicant at slot index `slot - 41` (`Grouping.FracturedArchive.js:310`).

---

## Lobby Overlay Mechanics
- Target Component: `component.LOBBY_NAMES` (`tfa_lobby:names`) (`Grouping.FracturedArchive.js:51`)
- Varbit `tfa_client_partystatus` (16386):
  - `0`: No party (`Grouping.FracturedArchive.js:52`)
  - `1`: In party, waiting in lobby (`Grouping.FracturedArchive.js:52`)
  - `2`: Raid active / ready to step inside (`Grouping.FracturedArchive.js:52`)
- Varp `tfa_mycontroller` (5913): Sets `party.controller` (`0x2000000 + id`), or `-1` if solo (`Grouping.FracturedArchive.js:53`).

---

## Completeness
**Complete**: Full button opcode decoding, script argument packing, interface rendering, and application processing implemented.
