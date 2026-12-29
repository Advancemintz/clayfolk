# Tools

Two scripts made the textures and the small data files of the Underclay's blocks. They are kept so that more can be made the same way. They need Python with numpy and Pillow.

```sh
python3 mod/tools/underclay_textures.py mod/src/main/resources/assets/clayfolk/textures /tmp/sheet.png
python3 mod/tools/underclay_data.py mod/src/main/resources
```

The first draws every texture from numbers and writes a sheet of all of them to look at. The second writes block states, models, loot tables, tags, recipes, the lands and the dimension, and adds words to `en_us.json` that are not there yet. Both write over what is there.
