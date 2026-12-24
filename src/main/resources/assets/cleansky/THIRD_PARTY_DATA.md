# Third-party data bundled with CleanSky

- skyblock-items.json: built from Hypixel's public item list (api.hypixel.net/v2/resources/skyblock/items) and item lore from the NotEnoughUpdates-REPO.
- npcs.json, leveling.json: from the NotEnoughUpdates-REPO (github.com/NotEnoughUpdates/NotEnoughUpdates-REPO).
- crimson/*.json: from the SkyHanni-REPO (github.com/SkyHanniStudios/SkyHanni-REPO).
- reforges.json: reforge names and reforge stones from the NotEnoughUpdates-REPO (constants/reforges.json, constants/reforgestones.json).
- Run split chat lines in features/RunSplits.java: from Odin's SplitsManager (github.com/odtheking/OdinFabric), BSD 3-Clause, Copyright (c) 2025, odtheking. Only the split names and chat-line patterns are used.
- Arrow Align solution table in features/dungeons/F7Devices.java: from Odin (github.com/odtheking/OdinFabric), BSD 3-Clause. The jar has no LICENSE file; author per its fabric.mod.json: Odtheking.
- Skin ID of the healer fairy in features/TiaHider.java: from the SkyHanni-REPO (github.com/hannibal002/SkyHanni-REPO, constants/Skulls.json); only this one ID.
- features/SpringBoots.java (note pitches and height table): from Odin's SpringBoots module (github.com/odtheking/Odin), BSD 3-Clause, license text below; own code.
- item-prices.json: crafting and forge recipes, reforge stones and the enchant lists per item type from the NotEnoughUpdates-REPO; names, NPC prices, star and gem slot costs from Hypixel's public item list. Built with tools/build-item-prices.py.
- dungeons/prices.json: price snapshot from Hypixel's public API (bazaar, auctions, item list), built with tools/build-prices.py.
- features/dungeons/simonsays/SimonSaysSolver.java (order rules for the skipped first round) and the menu titles / lore patterns in features/dungeons/CroesusHelper.java: after Odin's SimonSays and Croesus modules (github.com/odtheking/Odin), BSD 3-Clause, license text below; own code.

## NotEnoughUpdates-REPO
```
MIT License

Copyright (c) 2020 Moulberry

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## SkyHanni-REPO
```
MIT License

Copyright (c) 2022 hannibal2

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Odin (Arrow Align solutions)
```
BSD 3-Clause License

Copyright (c) Odtheking and Odin contributors

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

3. Neither the name of the copyright holder nor the names of its
   contributors may be used to endorse or promote products derived from
   this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

## collect.json, forge-times.json, sea-creatures.json, accessories.json
Generated by `tools/build-collect-data.py`: fairy souls, forge times and accessories from the NotEnoughUpdates-REPO (MIT); relics, Hoppity egg
places and sea creature messages from the SkyHanni-REPO (MIT). Licence texts: see the entries for these repositories above.

## M7 dragon positions
Spawn points, kill boxes and the spawn particle in `M7Dragons.java`: facts from Odin (BSD 3-Clause), see the Odin entry above.
