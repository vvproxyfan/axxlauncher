# UI Motion & UX Reference (for building pages)

How to use: when building or polishing a page, look up the relevant item by name. Each entry has:
- **Detail** = the key craft detail, taken from the on-screen captions of two source videos by @charles.unemployed.
- **Hint** = a short implementation suggestion (added by the assistant, not from the videos; adapt as needed).

Sources: V1 = "20 High Craft Transitions AI Won't Do Unless You Ask", V2 = "20 Principles of UX & Animation".

---

## Part 1: High-craft transitions (V1)

Ask for these explicitly; they are details that default generated UI usually skips.

| # | Name | Detail (what to notice) | Hint |
|---|---|---|---|
| 1 | 3D tilt | Glare under the cursor | Card tilts toward pointer (perspective + rotateX/Y); add a moving radial-gradient highlight at the cursor position |
| 2 | Number pop-in | Staggered digits | Animate each digit separately with a small delay between them |
| 3 | Text state swaps | Soft blur | Cross-swap text with a brief blur + fade between old and new |
| 4 | Confetti burst | Particles land on the button | Burst originates from / settles around the button that triggered it |
| 5 | Gooey plus reveal | Liquid stretch | Gooey/metaball effect (blur + contrast filter) as the plus expands into content |
| 6 | Icon swap | (no separate caption in video) | Swap icons with a quick scale/rotate + blur cross-fade |
| 7 | Success check | Heavy blur | Spinner/dot morphs into a check, passing through strong blur |
| 8 | Avatar group hover | Neighbours lift too | Hovered avatar rises; adjacent avatars lift slightly less |
| 9 | Card stack hover | Spring overshoot | Cards fan out with a spring that overshoots then settles |
| 10 | Error state shake | Smaller last shake | Shake decays: each swing smaller than the last |
| 11 | Input clear with dissolve | Shadow under each word | Cleared text dissolves word by word, each word with a soft shadow/blur |
| 12 | Skeleton loader and reveal | Blurred cross-fade | Skeleton cross-fades into real content with a blur transition |
| 13 | Text reveal | Second line trails | Lines reveal in sequence; later lines trail the first |
| 14 | Shimmer text | Soft-edged sweep | Gradient highlight sweeps across text with feathered edges |
| 15 | Organic shimmer | Edge glow | Shimmer that glows at the element's edges, uneven rather than mechanical |
| 16 | Dropdown menu morph | Grows from the button | Menu expands out of the trigger button's shape and position |
| 17 | Toast open/close | Leaves faster than it arrives | Exit duration shorter than enter duration |
| 18 | Like button | Scattered particles | Small particles scatter outward on like |
| 19 | Learn more hover | Arrow opening up | Arrow animates/extends on hover (e.g. grows or slides open) |
| 20 | Checkbox check | Check draws itself | Animate the checkmark's SVG stroke (stroke-dashoffset) |

---

## Part 2: UX & animation principles (V2)

### Classic animation principles
| # | Principle | Detail | Hint |
|---|---|---|---|
| 1 | Squash & stretch | Things squish on impact to show weight | Slight scaleY/scaleX deformation on landing or press |
| 2 | Anticipation wind-up | A small wind-up before the big move | Brief opposite-direction movement before the main motion |
| 3 | Staging the focus | Direct the eye to one thing at a time | One primary animation at a time; dim or hold others |
| 4 | Pose to pose | Set the key poses, let the rest fill in | Define start/end states, let the transition interpolate between them |
| 5 | Follow through | Parts keep moving after the main body stops | Secondary pieces settle slightly later than the main element |
| 6 | Slow in & slow out | Speed up and slow down, never constant | Use ease-in-out curves, not linear |
| 7 | Moving in arcs | Move along curves, not straight lines | Curved paths for movement between positions |
| 8 | Secondary action | A small flourish that backs up the main one | Subtle supporting motion (e.g. sparkle on a save) |
| 9 | Snappy timing | Duration sets the feel. Keep UI under 300ms | Default UI transitions to about 150–300ms |
| 10 | Exaggerated feedback | Push it past real so the moment lands | Overshoot or amplify feedback on key actions (e.g. error shake) |
| 11 | Solid drawing in 3D | Give flat things depth and volume | Add perspective, shadows, layering |
| 12 | Overall appeal | The sum of every detail, done with care | Polish consistency across all states |

### UX laws
| # | Law / principle | Detail | Hint |
|---|---|---|---|
| 13 | Fitts's law | Bigger, closer targets are faster to hit | Make primary actions large and near the user's focus |
| 14 | Bigger hit areas | The clickable zone can be bigger than it looks | Pad the hit area beyond the visible icon (video example: 24×24 visual → 44×44 hit area) |
| 15 | Hick's law | More choices, slower decisions | Limit options; group or progressively disclose |
| 16 | Miller's law | We hold about 7 things at once, so chunk it | Group content into small chunks |
| 17 | Doherty threshold | Respond within 400ms or it feels slow | Show feedback/loading state under 400ms (video example: 450ms feels slow, 100ms feels instant) |
| 18 | Postel's law | Accept messy input, give back clean output | Forgiving inputs (formats, spacing); normalize on output |
| 19 | Jakob's law | People expect your app to work like the others | Use familiar patterns and conventions |
| 20 | Frequency of use | The more it's used, the less it should animate | Frequent actions (e.g. menus, command lists) should be instant or minimal |

---

## Quick prompt starters (optional)

- "Apply Part 1 #1 (3D tilt) to the cards, including the glare under the cursor."
- "Follow Part 2 #9, #17 and #20: keep UI transitions under 300ms, show feedback within 400ms, and don't animate frequently used menus."
- "For the error state, use Part 1 #10 (shake where each swing is smaller)."

## Not included

The speakers' spoken narration was not transcribed (no reliable speech-to-text was available). Everything above comes from on-screen text.
