package com.eurowar.rts;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Transparent 2D tactical HUD, minimap, menu, and 3D RTS touch controller layered over GLSurfaceView.
 */
public class HudOverlayView extends View {
    private final GameEngine engine;
    private final SoundEngine sound;
    private final Rts3DRenderer renderer;
    private final Object engineLock;

    // Hitboxes
    private final RectF ukraineCardRect = new RectF();
    private final RectF russiaCardRect = new RectF();
    private final RectF modeToggleRect = new RectF();
    private final RectF playButtonRect = new RectF();

    private final RectF minimapRect = new RectF();
    private final RectF pauseBtnRect = new RectF();
    private final RectF soundBtnRect = new RectF();
    private final RectF menuBtnRect = new RectF();

    private final RectF tankCardRect = new RectF();
    private final RectF bmpCardRect = new RectF();
    private final RectF cmdCursorRect = new RectF();
    private final RectF cmdAllRect = new RectF();
    private final RectF cmdFireRect = new RectF();
    private final RectF cmdStopRect = new RectF();
    private final RectF cmdAutoRect = new RectF();

    private final RectF camRotLeftRect = new RectF();
    private final RectF camRotRightRect = new RectF();
    private final RectF camTiltRect = new RectF();
    private final RectF zoomFitRect = new RectF();
    private final RectF zoomOutRect = new RectF();
    private final RectF zoomInRect = new RectF();

    private final RectF overlayResumeRect = new RectF();
    private final RectF overlayRestartRect = new RectF();
    private final RectF overlayMenuRect = new RectF();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    // Minimap fog-of-war overlay (one pixel per fog cell, refreshed ~8 times per second)
    private Bitmap fogBitmap;
    private int[] fogPixels;
    private long fogBitmapStamp = 0L;

    // Touch state
    private static final int MODE_NONE = 0;
    private static final int MODE_MINIMAP = 1;
    private static final int MODE_SINGLE = 2;
    private static final int MODE_PINCH = 3;

    private int touchMode = MODE_NONE;
    private float downX, downY;
    private float lastX, lastY;
    private float prevMidX, prevMidY;
    private float prevPinchDist;
    private boolean dragged = false;

    private final float[] tmpScreen = new float[2];
    private final float[] tmpGround = new float[2];

    public HudOverlayView(Context context, GameEngine engine, SoundEngine sound,
                          Rts3DRenderer renderer, Object engineLock) {
        super(context);
        this.engine = engine;
        this.sound = sound;
        this.renderer = renderer;
        this.engineLock = engineLock;
        strokePaint.setStyle(Paint.Style.STROKE);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        synchronized (engineLock) {
            if (engine.state == GameEngine.GameState.MENU) {
                renderMenu(c, w, h);
                return;
            }

            renderFloatingWorldLabels(c);

            if (engine.boxSelecting) {
                float l = Math.min(engine.boxStartX, engine.boxEndX);
                float t = Math.min(engine.boxStartY, engine.boxEndY);
                float r = Math.max(engine.boxStartX, engine.boxEndX);
                float b = Math.max(engine.boxStartY, engine.boxEndY);
                fillPaint.setColor(0x3344FF66);
                c.drawRect(l, t, r, b, fillPaint);
                strokePaint.setColor(0xFF55FF77);
                strokePaint.setStrokeWidth(2.5f);
                c.drawRect(l, t, r, b, strokePaint);
            }

            renderHud(c, w, h);

            if (engine.state == GameEngine.GameState.PAUSED ||
                engine.state == GameEngine.GameState.VICTORY ||
                engine.state == GameEngine.GameState.DEFEAT) {
                renderOverlay(c, w, h);
            }
        }
    }

    private void renderFloatingWorldLabels(Canvas c) {
        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (!u.alive) continue;
            if (!engine.isVisibleToPlayer(u)) continue;
            if (!renderer.projectToScreen(u.x, 22f, u.y, tmpScreen)) continue;
            float sx = tmpScreen[0];
            float sy = tmpScreen[1];
            if (sx < -60f || sx > getWidth() + 60f || sy < -40f || sy > getHeight() + 40f) continue;

            if (u.selected || engine.camDist < 520f) {
                String tag = u.type.getShortModel(u.faction);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(u.selected ? 13f : 11.5f);
                float tw = textPaint.measureText(tag) + 12f;
                fillPaint.setColor(0xB8101612);
                c.drawRoundRect(sx - tw * 0.5f, sy - 20f, sx + tw * 0.5f, sy - 4f, 4f, 4f, fillPaint);
                textPaint.setColor(u.faction == Faction.UKRAINE ? 0xFF7EC8FF : 0xFFFF887D);
                c.drawText(tag, sx, sy - 8f, textPaint);
            }

            if (u.selected && u.reloadTimer > 0.05f) {
                float frac = 1f - Math.min(1f, u.reloadTimer / u.type.reloadTime);
                float bw = 34f;
                fillPaint.setColor(0xCC121212);
                c.drawRect(sx - bw * 0.5f, sy - 2f, sx + bw * 0.5f, sy + 2.5f, fillPaint);
                fillPaint.setColor(0xFFFFC933);
                c.drawRect(sx - bw * 0.5f, sy - 2f, sx - bw * 0.5f + bw * frac, sy + 2.5f, fillPaint);
            }
        }

        // Floating "УНИЧТОЖЕН!" text
        for (int i = 0; i < engine.particles.size(); i++) {
            Particle p = engine.particles.get(i);
            if (p.kind != Particle.Kind.TEXT || p.text == null) continue;
            if (!engine.isPointVisibleToPlayer(p.x, p.y)) continue;
            if (!renderer.projectToScreen(p.x, p.z, p.y, tmpScreen)) continue;
            float alpha = Math.min(1f, (1f - p.progress()) * 1.4f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(17f);
            textPaint.setColor(applyAlpha(p.color, alpha));
            c.drawText(p.text, tmpScreen[0], tmpScreen[1], textPaint);
        }
    }

    private void renderMenu(Canvas c, float w, float h) {
        // Translucent tactical tint so the live 3D village & IRL tanks shine behind the menu!
        c.drawColor(0x660E1410);

        float s = Math.max(0.75f, Math.min(1.35f, Math.min(w / 1280f, h / 720f)));

        // Top header banner
        RectF headerBox = new RectF(w * 0.5f - 370f * s, 16f * s, w * 0.5f + 370f * s, 96f * s);
        fillPaint.setColor(0xCC131B14);
        c.drawRoundRect(headerBox, 14f * s, 14f * s, fillPaint);
        strokePaint.setColor(0xFF4F6952);
        strokePaint.setStrokeWidth(2f);
        c.drawRoundRect(headerBox, 14f * s, 14f * s, strokePaint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFF2F5EE);
        textPaint.setTextSize(34f * s);
        c.drawText("ВОЙНА В ЕВРОПЕ: RTS 3D", w * 0.5f, 56f * s, textPaint);

        textPaint.setColor(0xFFBFD0B8);
        textPaint.setTextSize(15.5f * s);
        c.drawText("Версия 1.0  •  Село Степовое 3D  •  Реальная бронетехника  •  1 выстрел = уничтожение",
                w * 0.5f, 82f * s, textPaint);

        // Two faction cards positioned cleanly on left & right, leaving center 3D view visible!
        float cardW = 310f * s;
        float cardH = 215f * s;
        float gap = Math.min(360f * s, w * 0.30f);
        float cardTop = h * 0.5f - cardH * 0.52f;

        ukraineCardRect.set(w * 0.5f - gap * 0.5f - cardW, cardTop, w * 0.5f - gap * 0.5f, cardTop + cardH);
        russiaCardRect.set(w * 0.5f + gap * 0.5f, cardTop, w * 0.5f + gap * 0.5f + cardW, cardTop + cardH);

        drawFactionCard(c, ukraineCardRect, Faction.UKRAINE, engine.playerFaction == Faction.UKRAINE, s);
        drawFactionCard(c, russiaCardRect, Faction.RUSSIA, engine.playerFaction == Faction.RUSSIA, s);

        // Bottom controls bar
        float btnY = h - 102f * s;
        float toggleW = 280f * s;
        float playW = 230f * s;
        float btnH = 54f * s;

        modeToggleRect.set(w * 0.5f - toggleW * 0.5f - 130f * s, btnY,
                w * 0.5f + toggleW * 0.5f - 130f * s, btnY + btnH);
        fillPaint.setColor(0xDD1C271E);
        c.drawRoundRect(modeToggleRect, 12f * s, 12f * s, fillPaint);
        strokePaint.setColor(0xFF607C62);
        strokePaint.setStrokeWidth(2f);
        c.drawRoundRect(modeToggleRect, 12f * s, 12f * s, strokePaint);
        textPaint.setColor(0xFFE5F0E0);
        textPaint.setTextSize(16f * s);
        String modeLabel = engine.sandboxMode ? "Режим: Песочница (∞)" : "Режим: Стандарт (1400 оч.)";
        c.drawText(modeLabel, modeToggleRect.centerX(), modeToggleRect.centerY() + 6f * s, textPaint);

        playButtonRect.set(modeToggleRect.right + 20f * s, btnY,
                modeToggleRect.right + 20f * s + playW, btnY + btnH);
        fillPaint.setColor(0xFF2F8836);
        c.drawRoundRect(playButtonRect, 12f * s, 12f * s, fillPaint);
        strokePaint.setColor(0xFF7BE880);
        strokePaint.setStrokeWidth(3f);
        c.drawRoundRect(playButtonRect, 12f * s, 12f * s, strokePaint);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(23f * s);
        c.drawText("В БОЙ!", playButtonRect.centerX(), playButtonRect.centerY() + 8f * s, textPaint);
    }

    private void drawFactionCard(Canvas c, RectF r, Faction f, boolean selected, float s) {
        fillPaint.setColor(selected ? 0xE6223025 : 0xD4161D17);
        c.drawRoundRect(r, 16f * s, 16f * s, fillPaint);

        strokePaint.setColor(selected ? f.accentColor : 0xFF3E4D40);
        strokePaint.setStrokeWidth(selected ? 4f * s : 2f);
        c.drawRoundRect(r, 16f * s, 16f * s, strokePaint);

        drawFlag(c, f, r.left + 20f * s, r.top + 20f * s, 56f * s, 34f * s);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(25f * s);
        c.drawText(f.displayName, r.left + 88f * s, r.top + 43f * s, textPaint);

        textPaint.setColor(f.uiColor);
        textPaint.setTextSize(14f * s);
        c.drawText(f.shortTag + "  •  " + (selected ? "ВАША СТОРОНА" : "Нажмите для выбора"),
                r.left + 88f * s, r.top + 63f * s, textPaint);

        textPaint.setColor(0xFFDDE7D8);
        textPaint.setTextSize(15f * s);
        if (f == Faction.UKRAINE) {
            c.drawText("• Танк: Т-64БМ «Булат»", r.left + 22f * s, r.top + 104f * s, textPaint);
            c.drawText("• БМП: БМП-2 (30мм + ПТУР)", r.left + 22f * s, r.top + 130f * s, textPaint);
            c.drawText("• Позиция: Западный сектор", r.left + 22f * s, r.top + 156f * s, textPaint);
        } else {
            c.drawText("• Танк: Т-72Б3М (ДЗ Контакт-5)", r.left + 22f * s, r.top + 104f * s, textPaint);
            c.drawText("• БМП: БМП-3 (100мм + 30мм)", r.left + 22f * s, r.top + 130f * s, textPaint);
            c.drawText("• Позиция: Восточный сектор", r.left + 22f * s, r.top + 156f * s, textPaint);
        }

        textPaint.setColor(selected ? 0xFF7BE880 : 0xFF94A690);
        textPaint.setTextSize(13.5f * s);
        c.drawText(selected ? "✓ За противника играют боты" : "Выбрать эту сторону",
                r.left + 22f * s, r.bottom - 18f * s, textPaint);
    }

    private void drawFlag(Canvas c, Faction f, float x, float y, float fw, float fh) {
        if (f == Faction.UKRAINE) {
            fillPaint.setColor(f.flagColor1);
            c.drawRect(x, y, x + fw, y + fh * 0.5f, fillPaint);
            fillPaint.setColor(f.flagColor2);
            c.drawRect(x, y + fh * 0.5f, x + fw, y + fh, fillPaint);
        } else {
            float sh = fh / 3f;
            fillPaint.setColor(f.flagColor1);
            c.drawRect(x, y, x + fw, y + sh, fillPaint);
            fillPaint.setColor(f.flagColor2);
            c.drawRect(x, y + sh, x + fw, y + sh * 2f, fillPaint);
            fillPaint.setColor(f.flagColor3);
            c.drawRect(x, y + sh * 2f, x + fw, y + fh, fillPaint);
        }
        strokePaint.setColor(0xAAFFFFFF);
        strokePaint.setStrokeWidth(1.2f);
        c.drawRect(x, y, x + fw, y + fh, strokePaint);
    }

    private void renderHud(Canvas c, float w, float h) {
        float s = Math.max(0.7f, Math.min(1.25f, Math.min(w / 1280f, h / 720f)));

        // Top-left status bar
        float barW = 455f * s;
        float barH = 54f * s;
        RectF topBar = new RectF(12f * s, 10f * s, 12f * s + barW, 10f * s + barH);
        fillPaint.setColor(0xCC161E17);
        c.drawRoundRect(topBar, 10f * s, 10f * s, fillPaint);
        strokePaint.setColor(engine.playerFaction.uiColor);
        strokePaint.setStrokeWidth(2f);
        c.drawRoundRect(topBar, 10f * s, 10f * s, strokePaint);

        drawFlag(c, engine.playerFaction, topBar.left + 10f * s, topBar.top + 11f * s, 36f * s, 22f * s);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(15.5f * s);
        String ptsStr = engine.sandboxMode ? "∞" : String.valueOf(engine.playerPoints);
        c.drawText(engine.playerFaction.displayName + "   |   Очки: " + ptsStr,
                topBar.left + 56f * s, topBar.top + 24f * s, textPaint);

        textPaint.setColor(0xFFB5C7AE);
        textPaint.setTextSize(13f * s);
        int myAlive = engine.countAlive(engine.playerFaction);
        int botSeen = engine.countVisibleEnemies();
        c.drawText("Ваши: " + myAlive + "   Враги в поле зрения (" + engine.botFaction.shortTag + "): " + botSeen +
                        "   Уничтожено: " + engine.playerKills,
                topBar.left + 56f * s, topBar.top + 44f * s, textPaint);

        // Top-center utility buttons
        float btnH = 38f * s;
        float btnTop = 12f * s;
        float startX = topBar.right + 12f * s;
        pauseBtnRect.set(startX, btnTop, startX + 86f * s, btnTop + btnH);
        soundBtnRect.set(pauseBtnRect.right + 8f * s, btnTop, pauseBtnRect.right + 102f * s, btnTop + btnH);
        menuBtnRect.set(soundBtnRect.right + 8f * s, btnTop, soundBtnRect.right + 84f * s, btnTop + btnH);

        drawHudButton(c, pauseBtnRect, engine.state == GameEngine.GameState.PAUSED ? "ПУСК" : "ПАУЗА",
                0xFF283529, 0xFF5D755E, 13.5f * s);
        drawHudButton(c, soundBtnRect, engine.sound.isMuted() ? "ЗВУК: ✕" : "ЗВУК: ВКЛ",
                0xFF283529, 0xFF5D755E, 13f * s);
        drawHudButton(c, menuBtnRect, "МЕНЮ", 0xFF3A2826, 0xFF8A554E, 13.5f * s);

        // Top-right Minimap
        float mmW = 230f * s;
        float mmH = mmW * (VillageMap.HEIGHT / VillageMap.WIDTH);
        minimapRect.set(w - mmW - 14f * s, 10f * s, w - 14f * s, 10f * s + mmH);
        renderMinimap(c, minimapRect);

        // Bottom bar: Unit placement cards + Command buttons + 3D Camera controls
        float cardH = 74f * s;
        float cardW = 166f * s;
        float botY = h - cardH - 12f * s;

        tankCardRect.set(12f * s, botY, 12f * s + cardW, botY + cardH);
        bmpCardRect.set(tankCardRect.right + 8f * s, botY, tankCardRect.right + 8f * s + cardW, botY + cardH);

        drawUnitCard(c, tankCardRect, UnitType.TANK, s);
        drawUnitCard(c, bmpCardRect, UnitType.BMP, s);

        float cmdW = 78f * s;
        float cmdH = 54f * s;
        float cmdY = h - cmdH - 12f * s;
        float cmdX = bmpCardRect.right + 12f * s;

        cmdCursorRect.set(cmdX, cmdY, cmdX + cmdW, cmdY + cmdH);
        cmdAllRect.set(cmdCursorRect.right + 6f * s, cmdY, cmdCursorRect.right + 6f * s + cmdW, cmdY + cmdH);
        cmdFireRect.set(cmdAllRect.right + 6f * s, cmdY, cmdAllRect.right + 6f * s + cmdW, cmdY + cmdH);
        cmdStopRect.set(cmdFireRect.right + 6f * s, cmdY, cmdFireRect.right + 6f * s + cmdW * 0.82f, cmdY + cmdH);
        cmdAutoRect.set(cmdStopRect.right + 6f * s, cmdY, cmdStopRect.right + 6f * s + cmdW * 1.12f, cmdY + cmdH);

        boolean cursorActive = engine.placementType == null && !engine.fireOrderMode;
        drawHudButton(c, cmdCursorRect, "ВЫБОР",
                cursorActive ? 0xFF2B5434 : 0xFF1F2820,
                cursorActive ? 0xFF66EE77 : 0xFF4A5B4C, 13f * s);
        drawHudButton(c, cmdAllRect, "ВСЕ (" + myAlive + ")",
                0xFF233025, 0xFF536A55, 13f * s);
        drawHudButton(c, cmdFireRect, "ОГОНЬ!",
                engine.fireOrderMode ? 0xFF7A281E : 0xFF3B2420,
                engine.fireOrderMode ? 0xFFFF6644 : 0xFF884B43, 13.5f * s);
        drawHudButton(c, cmdStopRect, "СТОП",
                0xFF2A2D28, 0xFF5B6158, 12.5f * s);
        drawHudButton(c, cmdAutoRect, engine.autoFire ? "АВТО: ВКЛ" : "АВТО: ВЫКЛ",
                engine.autoFire ? 0xFF233D29 : 0xFF2B2422,
                engine.autoFire ? 0xFF58B968 : 0xFF755752, 12f * s);

        // 3D Camera controls on bottom-right
        float zSz = 40f * s;
        float camY = h - zSz - 12f * s;
        zoomInRect.set(w - zSz - 12f * s, camY, w - 12f * s, camY + zSz);
        zoomOutRect.set(zoomInRect.left - zSz - 6f * s, camY, zoomInRect.left - 6f * s, camY + zSz);
        zoomFitRect.set(zoomOutRect.left - zSz * 1.35f - 6f * s, camY, zoomOutRect.left - 6f * s, camY + zSz);
        camTiltRect.set(zoomFitRect.left - zSz * 1.25f - 6f * s, camY, zoomFitRect.left - 6f * s, camY + zSz);
        camRotRightRect.set(camTiltRect.left - zSz - 6f * s, camY, camTiltRect.left - 6f * s, camY + zSz);
        camRotLeftRect.set(camRotRightRect.left - zSz - 6f * s, camY, camRotRightRect.left - 6f * s, camY + zSz);

        drawHudButton(c, camRotLeftRect, "⟲", 0xFF202A22, 0xFF4D6150, 18f * s);
        drawHudButton(c, camRotRightRect, "⟳", 0xFF202A22, 0xFF4D6150, 18f * s);
        drawHudButton(c, camTiltRect, "3D∠", 0xFF202A22, 0xFF4D6150, 12f * s);
        drawHudButton(c, zoomFitRect, "КАРТА", 0xFF202A22, 0xFF4D6150, 11.5f * s);
        drawHudButton(c, zoomOutRect, "−", 0xFF202A22, 0xFF4D6150, 20f * s);
        drawHudButton(c, zoomInRect, "+", 0xFF202A22, 0xFF4D6150, 20f * s);

        // Contextual banner / Toast
        String banner = null;
        if (engine.toastTimer > 0f && engine.toastMessage != null && !engine.toastMessage.isEmpty()) {
            banner = engine.toastMessage;
        } else if (engine.placementType != null) {
            banner = "Высадка 3D: " + engine.placementType.getLocalizedName(engine.playerFaction) +
                    " — тапните в своей зоне (тяните для обзора)";
        } else if (engine.fireOrderMode) {
            banner = "Приказ ОГОНЬ: тапните по врагу или по точке на карте!";
        } else if (engine.countSelected() > 0) {
            banner = "Выбрано: " + engine.countSelected() +
                    "  •  Тап по земле — ехать  •  Тап по врагу — ОГОНЬ!";
        }

        if (banner != null) {
            textPaint.setTextSize(14f * s);
            float tw = textPaint.measureText(banner) + 32f * s;
            float bh = 28f * s;
            float bx = w * 0.5f - tw * 0.5f;
            float by = botY - bh - 10f * s;
            fillPaint.setColor(0xCC121813);
            c.drawRoundRect(bx, by, bx + tw, by + bh, 8f * s, 8f * s, fillPaint);
            strokePaint.setColor(0xFF516B54);
            strokePaint.setStrokeWidth(1.5f);
            c.drawRoundRect(bx, by, bx + tw, by + bh, 8f * s, 8f * s, strokePaint);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(0xFFF2F7EE);
            c.drawText(banner, w * 0.5f, by + 19f * s, textPaint);
        }
    }

    private void drawUnitCard(Canvas c, RectF r, UnitType type, float s) {
        boolean active = engine.placementType == type;
        boolean affordable = engine.canAfford(engine.playerFaction, type);

        fillPaint.setColor(active ? 0xFF26402B : (affordable ? 0xCC1A221B : 0xCC1C1818));
        c.drawRoundRect(r, 10f * s, 10f * s, fillPaint);

        strokePaint.setColor(active ? engine.playerFaction.accentColor : (affordable ? 0xFF4F6652 : 0xFF553835));
        strokePaint.setStrokeWidth(active ? 3f : 1.8f);
        c.drawRoundRect(r, 10f * s, 10f * s, strokePaint);

        // Mini silhouette badge on left
        fillPaint.setColor(engine.playerFaction.hullColor);
        c.drawRoundRect(r.left + 10f * s, r.top + 20f * s, r.left + 48f * s, r.top + 48f * s, 6f * s, 6f * s, fillPaint);
        fillPaint.setColor(engine.playerFaction.turretColor);
        c.drawCircle(r.left + 29f * s, r.top + 34f * s, type == UnitType.TANK ? 10f * s : 7.5f * s, fillPaint);
        strokePaint.setColor(0xFFD0D8CC);
        strokePaint.setStrokeWidth(type == UnitType.TANK ? 3.2f * s : 2.1f * s);
        c.drawLine(r.left + 29f * s, r.top + 34f * s, r.left + 50f * s, r.top + 34f * s, strokePaint);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(affordable ? Color.WHITE : 0xFF9E8A8A);
        textPaint.setTextSize(13.5f * s);
        String label = type == UnitType.TANK ? "Танк" : "БМП";
        c.drawText(label + " (" + type.getShortModel(engine.playerFaction) + ")",
                r.left + 56f * s, r.top + 24f * s, textPaint);

        textPaint.setColor(engine.sandboxMode ? 0xFF90EE90 : (affordable ? 0xFFF4C41A : 0xFFFF6B5E));
        textPaint.setTextSize(13f * s);
        String costText = engine.sandboxMode ? "Бесплатно" : ("Цена: " + type.cost);
        c.drawText(costText, r.left + 56f * s, r.top + 45f * s, textPaint);

        textPaint.setColor(0xFF9CB098);
        textPaint.setTextSize(11f * s);
        String roleText = type == UnitType.TANK ? "3D • 125мм • 1 выстр." : "3D • Быстрый • автопуш.";
        c.drawText(roleText, r.left + 56f * s, r.top + 62f * s, textPaint);
    }

    private void drawHudButton(Canvas c, RectF r, String label, int bg, int border, float textSize) {
        fillPaint.setColor(bg);
        c.drawRoundRect(r, 8f, 8f, fillPaint);
        strokePaint.setColor(border);
        strokePaint.setStrokeWidth(2f);
        c.drawRoundRect(r, 8f, 8f, strokePaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(textSize);
        c.drawText(label, r.centerX(), r.centerY() + textSize * 0.35f, textPaint);
    }

    private void renderMinimap(Canvas c, RectF mr) {
        fillPaint.setColor(0xDD273623);
        c.drawRoundRect(mr, 6f, 6f, fillPaint);

        float sx = mr.width() / VillageMap.WIDTH;
        float sy = mr.height() / VillageMap.HEIGHT;

        fillPaint.setColor(0x331F78D1);
        c.drawRect(mr.left + VillageMap.UKRAINE_ZONE.left * sx, mr.top + VillageMap.UKRAINE_ZONE.top * sy,
                mr.left + VillageMap.UKRAINE_ZONE.right * sx, mr.top + VillageMap.UKRAINE_ZONE.bottom * sy, fillPaint);
        fillPaint.setColor(0x33D63B2F);
        c.drawRect(mr.left + VillageMap.RUSSIA_ZONE.left * sx, mr.top + VillageMap.RUSSIA_ZONE.top * sy,
                mr.left + VillageMap.RUSSIA_ZONE.right * sx, mr.top + VillageMap.RUSSIA_ZONE.bottom * sy, fillPaint);

        fillPaint.setColor(0xFF6B6353);
        for (VillageMap.RoadRect road : engine.map.roads) {
            c.drawRect(mr.left + road.rect.left * sx, mr.top + road.rect.top * sy,
                    mr.left + road.rect.right * sx, mr.top + road.rect.bottom * sy, fillPaint);
        }

        fillPaint.setColor(0xFF2B6785);
        c.drawRect(mr.left + engine.map.pondRect.left * sx, mr.top + engine.map.pondRect.top * sy,
                mr.left + engine.map.pondRect.right * sx, mr.top + engine.map.pondRect.bottom * sy, fillPaint);

        fillPaint.setColor(0xFFA86A50);
        for (VillageMap.House h : engine.map.houses) {
            c.drawRect(mr.left + h.rect.left * sx, mr.top + h.rect.top * sy,
                    mr.left + h.rect.right * sx, mr.top + h.rect.bottom * sy, fillPaint);
        }

        drawMinimapFog(c, mr);

        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (!u.alive) continue;
            if (!engine.isVisibleToPlayer(u)) continue;
            fillPaint.setColor(u.faction == Faction.UKRAINE ? 0xFF38A6FF : 0xFFFF4A3D);
            c.drawCircle(mr.left + u.x * sx, mr.top + u.y * sy,
                    u.type == UnitType.TANK ? 3.5f : 2.5f, fillPaint);
        }

        float visW = engine.getApproxViewHalfWidth();
        float visH = engine.getApproxViewHalfHeight();
        float vl = Math.max(0f, engine.camX - visW);
        float vt = Math.max(0f, engine.camY - visH);
        float vr = Math.min(VillageMap.WIDTH, engine.camX + visW);
        float vb = Math.min(VillageMap.HEIGHT, engine.camY + visH);

        strokePaint.setColor(Color.WHITE);
        strokePaint.setStrokeWidth(1.5f);
        c.drawRect(mr.left + vl * sx, mr.top + vt * sy, mr.left + vr * sx, mr.top + vb * sy, strokePaint);

        strokePaint.setColor(0xFF6A836C);
        strokePaint.setStrokeWidth(2f);
        c.drawRoundRect(mr, 6f, 6f, strokePaint);
    }

    private void drawMinimapFog(Canvas c, RectF mr) {
        FogOfWar fw = engine.fog;
        if (fogBitmap == null || fogBitmap.getWidth() != fw.cols || fogBitmap.getHeight() != fw.rows) {
            fogBitmap = Bitmap.createBitmap(fw.cols, fw.rows, Bitmap.Config.ARGB_8888);
            fogPixels = new int[fw.cols * fw.rows];
            fogBitmapStamp = 0L;
        }
        long now = System.currentTimeMillis();
        if (now - fogBitmapStamp > 120L) {
            fogBitmapStamp = now;
            for (int i = 0; i < fogPixels.length; i++) {
                int a = (int) ((1f - fw.value[i]) * 175f);
                fogPixels[i] = (a << 24) | 0x0A0F0C;
            }
            fogBitmap.setPixels(fogPixels, 0, fw.cols, 0, 0, fw.cols, fw.rows);
        }
        c.drawBitmap(fogBitmap, null, mr, bitmapPaint);
    }

    private void renderOverlay(Canvas c, float w, float h) {
        c.drawColor(0xAA0C110D);

        float s = Math.max(0.75f, Math.min(1.25f, Math.min(w / 1280f, h / 720f)));
        float boxW = 480f * s;
        float boxH = 310f * s;
        RectF box = new RectF(w * 0.5f - boxW * 0.5f, h * 0.5f - boxH * 0.5f,
                w * 0.5f + boxW * 0.5f, h * 0.5f + boxH * 0.5f);

        fillPaint.setColor(0xFF1A231B);
        c.drawRoundRect(box, 16f * s, 16f * s, fillPaint);

        int borderCol = 0xFF708C72;
        String title = "ПАУЗА";
        if (engine.state == GameEngine.GameState.VICTORY) {
            title = "ПОБЕДА!";
            borderCol = 0xFF4CE066;
        } else if (engine.state == GameEngine.GameState.DEFEAT) {
            title = "ПОРАЖЕНИЕ";
            borderCol = 0xFFFF5244;
        }

        strokePaint.setColor(borderCol);
        strokePaint.setStrokeWidth(3f);
        c.drawRoundRect(box, 16f * s, 16f * s, strokePaint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(borderCol);
        textPaint.setTextSize(34f * s);
        c.drawText(title, box.centerX(), box.top + 54f * s, textPaint);

        textPaint.setColor(0xFFE0EAE0);
        textPaint.setTextSize(17f * s);
        c.drawText("Сторона: " + engine.playerFaction.displayName +
                "  vs  Боты (" + engine.botFaction.displayName + ")",
                box.centerX(), box.top + 96f * s, textPaint);
        c.drawText("Уничтожено врагов: " + engine.playerKills + "   |   Ваши потери: " + engine.playerLosses,
                box.centerX(), box.top + 132f * s, textPaint);

        int secs = (int) engine.matchTime;
        c.drawText(String.format("Время боя: %02d:%02d", secs / 60, secs % 60),
                box.centerX(), box.top + 166f * s, textPaint);

        float btnW = 190f * s;
        float btnH = 48f * s;
        if (engine.state == GameEngine.GameState.PAUSED) {
            overlayResumeRect.set(box.centerX() - btnW * 0.5f, box.top + 190f * s,
                    box.centerX() + btnW * 0.5f, box.top + 190f * s + btnH);
            drawHudButton(c, overlayResumeRect, "ПРОДОЛЖИТЬ", 0xFF337A37, 0xFF7CE67F, 16f * s);
        } else {
            overlayResumeRect.setEmpty();
        }

        float rowY = box.bottom - btnH - 18f * s;
        overlayRestartRect.set(box.centerX() - btnW - 10f * s, rowY, box.centerX() - 10f * s, rowY + btnH);
        overlayMenuRect.set(box.centerX() + 10f * s, rowY, box.centerX() + 10f * s + btnW, rowY + btnH);
        drawHudButton(c, overlayRestartRect, "ЗАНОВО", 0xFF2E4932, 0xFF669B6D, 16f * s);
        drawHudButton(c, overlayMenuRect, "В МЕНЮ", 0xFF472C2B, 0xFF9C5D59, 16f * s);
    }

    // -------------------------------------------------------------------------
    // Touch Handling -> 3D Camera, Raycasting, Box Select, Placement & Commands
    // -------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        synchronized (engineLock) {
            return handleTouchLocked(event);
        }
    }

    private boolean handleTouchLocked(MotionEvent e) {
        int action = e.getActionMasked();
        float x = e.getX();
        float y = e.getY();

        if (engine.state == GameEngine.GameState.MENU) {
            if (action == MotionEvent.ACTION_UP) {
                if (ukraineCardRect.contains(x, y)) {
                    engine.playerFaction = Faction.UKRAINE;
                    sound.playClick();
                } else if (russiaCardRect.contains(x, y)) {
                    engine.playerFaction = Faction.RUSSIA;
                    sound.playClick();
                } else if (modeToggleRect.contains(x, y)) {
                    engine.sandboxMode = !engine.sandboxMode;
                    sound.playClick();
                } else if (playButtonRect.contains(x, y)) {
                    sound.playClick();
                    engine.startBattle(engine.playerFaction, engine.sandboxMode);
                }
            }
            return true;
        }

        if (engine.state == GameEngine.GameState.PAUSED ||
            engine.state == GameEngine.GameState.VICTORY ||
            engine.state == GameEngine.GameState.DEFEAT) {
            if (action == MotionEvent.ACTION_UP) {
                if (engine.state == GameEngine.GameState.PAUSED && overlayResumeRect.contains(x, y)) {
                    engine.state = GameEngine.GameState.PLAYING;
                    sound.playClick();
                } else if (overlayRestartRect.contains(x, y)) {
                    sound.playClick();
                    engine.startBattle(engine.playerFaction, engine.sandboxMode);
                } else if (overlayMenuRect.contains(x, y)) {
                    sound.playClick();
                    engine.state = GameEngine.GameState.MENU;
                } else if (engine.state == GameEngine.GameState.PAUSED && pauseBtnRect.contains(x, y)) {
                    engine.state = GameEngine.GameState.PLAYING;
                    sound.playClick();
                }
            }
            return true;
        }

        // PLAYING state
        if (action == MotionEvent.ACTION_DOWN) {
            if (handleHudDown(x, y)) {
                touchMode = MODE_NONE;
                return true;
            }
            if (minimapRect.contains(x, y)) {
                touchMode = MODE_MINIMAP;
                jumpCameraFromMinimap(x, y);
                return true;
            }
            touchMode = MODE_SINGLE;
            downX = x;
            downY = y;
            lastX = x;
            lastY = y;
            dragged = false;
            engine.boxSelecting = false;
            return true;
        }

        if (action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() >= 2) {
            touchMode = MODE_PINCH;
            engine.boxSelecting = false;
            prevMidX = (e.getX(0) + e.getX(1)) * 0.5f;
            prevMidY = (e.getY(0) + e.getY(1)) * 0.5f;
            prevPinchDist = dist(e.getX(0), e.getY(0), e.getX(1), e.getY(1));
            return true;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (touchMode == MODE_MINIMAP) {
                jumpCameraFromMinimap(x, y);
                return true;
            }
            if (touchMode == MODE_PINCH && e.getPointerCount() >= 2) {
                float midX = (e.getX(0) + e.getX(1)) * 0.5f;
                float midY = (e.getY(0) + e.getY(1)) * 0.5f;
                float d = dist(e.getX(0), e.getY(0), e.getX(1), e.getY(1));

                panCameraByScreenDelta(midX - prevMidX, midY - prevMidY);

                if (prevPinchDist > 12f && d > 12f) {
                    float factor = prevPinchDist / d;
                    engine.camDist *= factor;
                }
                engine.clampCamera();
                prevMidX = midX;
                prevMidY = midY;
                prevPinchDist = d;
                return true;
            }
            if (touchMode == MODE_SINGLE) {
                if (dist(downX, downY, x, y) > 18f) {
                    dragged = true;
                }
                if (dragged) {
                    if (engine.placementType != null) {
                        panCameraByScreenDelta(x - lastX, y - lastY);
                        engine.clampCamera();
                    } else {
                        engine.boxSelecting = true;
                        engine.boxStartX = downX;
                        engine.boxStartY = downY;
                        engine.boxEndX = x;
                        engine.boxEndY = y;
                    }
                }
                lastX = x;
                lastY = y;
            }
            return true;
        }

        if (action == MotionEvent.ACTION_POINTER_UP) {
            if (e.getPointerCount() <= 2) {
                touchMode = MODE_NONE;
            }
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (touchMode == MODE_SINGLE) {
                if (engine.boxSelecting) {
                    engine.boxSelecting = false;
                    selectUnitsInScreenBox(engine.boxStartX, engine.boxStartY, engine.boxEndX, engine.boxEndY);
                } else if (!dragged) {
                    handleWorldTap(x, y);
                }
            }
            engine.boxSelecting = false;
            touchMode = MODE_NONE;
            return true;
        }

        return true;
    }

    private void panCameraByScreenDelta(float dx, float dy) {
        float scale = engine.camDist / Math.max(400f, engine.screenH);
        double yawRad = Math.toRadians(engine.camYawDeg);
        float cosY = (float) Math.cos(yawRad);
        float sinY = (float) Math.sin(yawRad);

        // Screen right -> +rightVec; Screen down -> +backVec
        float moveRight = -dx * scale;
        float moveBack = -dy * scale * 1.25f;

        engine.camX += moveRight * cosY + moveBack * sinY;
        engine.camY += -moveRight * sinY + moveBack * cosY;
    }

    private void selectUnitsInScreenBox(float x1, float y1, float x2, float y2) {
        float left = Math.min(x1, x2);
        float right = Math.max(x1, x2);
        float top = Math.min(y1, y2);
        float bottom = Math.max(y1, y2);
        int count = 0;

        for (int i = 0; i < engine.units.size(); i++) {
            Unit u = engine.units.get(i);
            if (u.alive && u.faction == engine.playerFaction &&
                renderer.projectToScreen(u.x, 8f, u.y, tmpScreen) &&
                tmpScreen[0] >= left && tmpScreen[0] <= right &&
                tmpScreen[1] >= top && tmpScreen[1] <= bottom) {
                u.selected = true;
                count++;
            } else {
                u.selected = false;
            }
        }
        if (count > 0) {
            engine.placementType = null;
            sound.playClick();
        }
    }

    private boolean handleHudDown(float x, float y) {
        if (pauseBtnRect.contains(x, y)) {
            engine.state = GameEngine.GameState.PAUSED;
            sound.playClick();
            return true;
        }
        if (soundBtnRect.contains(x, y)) {
            sound.toggleMute();
            sound.playClick();
            return true;
        }
        if (menuBtnRect.contains(x, y)) {
            sound.playClick();
            engine.state = GameEngine.GameState.MENU;
            return true;
        }
        if (tankCardRect.contains(x, y)) {
            engine.placementType = (engine.placementType == UnitType.TANK) ? null : UnitType.TANK;
            engine.fireOrderMode = false;
            sound.playClick();
            return true;
        }
        if (bmpCardRect.contains(x, y)) {
            engine.placementType = (engine.placementType == UnitType.BMP) ? null : UnitType.BMP;
            engine.fireOrderMode = false;
            sound.playClick();
            return true;
        }
        if (cmdCursorRect.contains(x, y)) {
            engine.placementType = null;
            engine.fireOrderMode = false;
            sound.playClick();
            return true;
        }
        if (cmdAllRect.contains(x, y)) {
            engine.selectAllPlayerUnits();
            return true;
        }
        if (cmdFireRect.contains(x, y)) {
            if (engine.countSelected() == 0) {
                engine.selectAllPlayerUnits();
            }
            if (engine.countSelected() > 0) {
                engine.fireOrderMode = !engine.fireOrderMode;
                engine.placementType = null;
                sound.playClick();
            }
            return true;
        }
        if (cmdStopRect.contains(x, y)) {
            engine.stopSelectedUnits();
            return true;
        }
        if (cmdAutoRect.contains(x, y)) {
            engine.autoFire = !engine.autoFire;
            sound.playClick();
            engine.showToast(engine.autoFire ? "Авто-огонь: ВКЛ" : "Авто-огонь: ВЫКЛ (только по приказу)");
            return true;
        }
        if (camRotLeftRect.contains(x, y)) {
            engine.camYawDeg -= 30f;
            sound.playClick();
            return true;
        }
        if (camRotRightRect.contains(x, y)) {
            engine.camYawDeg += 30f;
            sound.playClick();
            return true;
        }
        if (camTiltRect.contains(x, y)) {
            if (engine.camPitchDeg < 42f) engine.camPitchDeg = 48f;
            else if (engine.camPitchDeg < 62f) engine.camPitchDeg = 72f;
            else engine.camPitchDeg = 32f;
            engine.clampCamera();
            sound.playClick();
            return true;
        }
        if (zoomInRect.contains(x, y)) {
            engine.camDist *= 0.80f;
            engine.clampCamera();
            sound.playClick();
            return true;
        }
        if (zoomOutRect.contains(x, y)) {
            engine.camDist *= 1.25f;
            engine.clampCamera();
            sound.playClick();
            return true;
        }
        if (zoomFitRect.contains(x, y)) {
            engine.camX = VillageMap.WIDTH * 0.5f;
            engine.camY = VillageMap.HEIGHT * 0.5f;
            engine.camDist = 1900f;
            engine.camPitchDeg = 58f;
            engine.camYawDeg = 0f;
            engine.clampCamera();
            sound.playClick();
            return true;
        }
        return false;
    }

    private void handleWorldTap(float sx, float sy) {
        boolean hitGround = renderer.screenToGround(sx, sy, tmpGround);

        if (engine.placementType != null) {
            if (hitGround) {
                engine.spawnUnit(engine.playerFaction, engine.placementType, tmpGround[0], tmpGround[1], false);
            }
            return;
        }

        if (engine.fireOrderMode) {
            Unit enemy = renderer.pickUnitAtScreen(sx, sy, engine.botFaction, engine.camDist);
            if (enemy != null) {
                engine.issueAttackOrderOn(enemy);
            } else if (hitGround) {
                engine.issueGroundFire(tmpGround[0], tmpGround[1]);
            }
            engine.fireOrderMode = false;
            return;
        }

        // Check friendly unit tap -> select
        Unit friendly = renderer.pickUnitAtScreen(sx, sy, engine.playerFaction, engine.camDist);
        if (friendly != null) {
            for (int i = 0; i < engine.units.size(); i++) {
                engine.units.get(i).selected = false;
            }
            friendly.selected = true;
            sound.playClick();
            return;
        }

        // Check enemy unit tap -> attack order
        Unit enemy = renderer.pickUnitAtScreen(sx, sy, engine.botFaction, engine.camDist);
        if (enemy != null) {
            if (engine.countSelected() > 0) {
                engine.issueAttackOrderOn(enemy);
            } else {
                engine.showToast("Сначала выберите свою технику (тап или рамка)");
            }
            return;
        }

        // Empty 3D terrain tap -> formation move
        if (hitGround && engine.countSelected() > 0) {
            engine.issueFormationMove(tmpGround[0], tmpGround[1]);
        }
    }

    private void jumpCameraFromMinimap(float sx, float sy) {
        float nx = (sx - minimapRect.left) / minimapRect.width();
        float ny = (sy - minimapRect.top) / minimapRect.height();
        nx = Math.max(0f, Math.min(1f, nx));
        ny = Math.max(0f, Math.min(1f, ny));
        engine.camX = nx * VillageMap.WIDTH;
        engine.camY = ny * VillageMap.HEIGHT;
        engine.clampCamera();
    }

    private static float dist(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static int applyAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (Color.alpha(color) * alpha)));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }
}


