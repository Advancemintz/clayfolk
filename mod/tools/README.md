# Tools

Four scripts made the textures and the small data files of the Underclay's blocks, things and animals. They are kept so that more can be made the same way. They need Python with numpy and Pillow.

```sh
python3 mod/tools/underclay_textures.py mod/src/main/resources/assets/clayfolk/textures /tmp/sheet.png
python3 mod/tools/underclay_data.py mod/src/main/resources /tmp/minecraft
python3 mod/tools/underclay_beasts.py mod/src/main/resources/assets/clayfolk/textures /tmp/beasts.png
python3 mod/tools/legion_art.py mod/src/main/resources
```

The first draws every texture from numbers and writes a sheet of all of them to look at. For each piece of clay armour it also draws what a glaze is laid over: the faces of its tiles, which the game then colours. The fourth draws mended shards from the shards of the first and writes that block's files. The second writes block states, models, loot tables, tags, recipes, the lands and the dimension, and adds words to `en_us.json` that are not there yet. The third paints the skins of the animals, soft, baked and of the caves, of the sherdling, of Old Crazing, of the Bottle Kiln and of the Empress of Kaolin, with their spawn eggs, and a sheet of them. A baked animal gets two more pictures, laid over it while it is hot and while it is crazed, Old Crazing one for the light in its cracks, and the Bottle Kiln one for its fire. The boxes it paints are written beside each animal, and are the same numbers as the models in `client/under/BeastRenderers.java` and `BossRenderers.java`: change both together. All three write over what is there.

The second argument of the data script is a folder with the game's own `assets` unpacked from its jar. The block states of stairs, slabs and walls are long, so they are copied from the game's brick ones with our names put in. Without it, those files are left as they are.
