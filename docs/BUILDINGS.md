# Building files

Plans are in `mod/src/main/resources/clayfolk/buildings/`. Each is a list of layers, lowest first. A layer is a list of rows, back first, and a row is one letter for each piece, left to right. So you look down on the building with its door towards you. `.` is nothing.

**Never change a plan that has been in a release.** Cities remember which of its pieces are up by number, so repairs would scramble buildings that already stand. Draw a new file, and add it to `NEWER` in `Blueprint.java` if it takes the place of an old one.

## Materials

| Letter | What | Shape |
|---|---|---|
| `w` `r` `l` `b` `c` | The faction's walls, roof, logs, base, cloth | Cube |
| `f` `p` `s` | The faction's planks | Cube, post, slab |
| `g` `e` `y` `o` `k` `i` `h` `x` `n` | Glass, dirt, clay, sandstone, black, white, terracotta, red, blue | Cube |
| `q` | White wool | Post |

## Signs

| Sign | Shape | Material on its own |
|---|---|---|
| `^` `>` `v` `<` | Stairs, rising towards the back, right, front, left | Roof |
| `A` `]` `V` `[` | The same, upside down | Roof |
| `-` `\|` | A window pane, running left to right, or back to front | Glass |
| `~` `}` `_` `{` | A door leaf along the back, right, front, left side of its place | Planks |

## Other mixtures

For anything else, a file can have a `key` with letters of its own. Each stands for a material and then a sign. Here `=` means a slab, `!` a post and `#` a cube:

```json
{
	"note": "Steps of base stone, and a slab of roof",
	"key": { "1": "b^", "2": "r=" },
	"layers": [ ["1"], ["2"] ]
}
```

Everything turns with the building. A door leaf does not move: draw it open or shut.
