set +e
echo "=== Minecraft atlas methods"; javap -cp "$CP" net.minecraft.client.Minecraft | grep -i -E "atlas|material|sprite"
for j in $(echo "$CP" | tr ':' '\n'); do unzip -l "$j" 2>/dev/null | awk '{print $4}' | grep -E "(AtlasManager|AtlasIds|TextureAtlas|SpriteGetter|MaterialSet|SpriteFinder|/Material)\.class$"; done | sort -u > /tmp/c.txt
cat /tmp/c.txt
for c in $(sed 's/\.class$//; s#/#.#g' /tmp/c.txt); do echo "=== $c"; javap -cp "$CP" "$c" | head -40; done
echo "=== MutableQuadView"; javap -cp "$CP" net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView | head -80
echo "=== QuadView"; javap -cp "$CP" net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView | head -60
