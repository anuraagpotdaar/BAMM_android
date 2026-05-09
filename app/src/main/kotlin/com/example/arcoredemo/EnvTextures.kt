package com.example.arcoredemo

import android.content.res.AssetManager
import com.google.android.filament.Engine
import com.google.android.filament.Texture
import io.github.sceneview.texture.ImageTexture

fun loadSkyTexture(engine: Engine, assets: AssetManager): Texture =
    ImageTexture.Builder()
        .bitmap(assets, "textures/sky.jpg")
        .build(engine)

fun loadGroundTexture(engine: Engine, assets: AssetManager): Texture =
    ImageTexture.Builder()
        .bitmap(assets, "textures/ground.jpg")
        .build(engine)
