# Tools

Two scripts made the textures and the small data files of the Underclay's blocks. They are kept so that more can be made the same way. They need Python with numpy and Pillow.

```sh
python3 mod/tools/underclay_textures.py mod/src/main/resources/assets/clayfolk/textures /tmp/sheet.png
python3 mod/tools/underclay_data.py mod/src/main/resources /tmp/minecraft
```

The first draws every texture from numbers and writes a sheet of all of them to look at. The second writes block states, models, loot tables, tags, recipes, the lands and the dimension, and adds words to `en_us.json` that are not there yet. Both write over what is there.

The second argument of the data script is a folder with the game's own `assets` unpacked from its jar. The block states of stairs, slabs and walls are long, so they are copied from the game's brick ones with our names put in. Without it, those files are left as they are.
