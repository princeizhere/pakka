#!/usr/bin/env python3
"""
Generates the specimen cheques bundled in app/src/main/assets/samples.

They use a fictitious bank and are watermarked SPECIMEN: they exist so anyone can try
Pakka's Check pipeline without a real cheque. Field positions follow the CTS-2010
proportions used by app.pakka.core.cheque.ChequeLayout.

Handwriting: Caveat (SIL Open Font License), downloaded to tools/fonts by the setup step.
Usage:  python3 -I tools/generate_samples.py
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent
OUT = ROOT.parent / "app" / "src" / "main" / "assets" / "samples"
FONTS = ROOT / "fonts"
W, H = 2200, 1000  # aspect 2.2, like a 203 x 92 mm CTS leaf

PRINT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
PRINT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
MONO = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
HAND = str(FONTS / "Caveat.ttf")
DIGITS = str(FONTS / "Kalam-Regular.ttf")  # clearer handwritten numerals

INK = (24, 38, 110)      # ballpoint blue
PRINTED = (60, 70, 90)
RULE = (150, 160, 175)


def font(path, size):
    return ImageFont.truetype(path, size)


def X(f):
    return int(f * W)


def Y(f):
    return int(f * H)


def paper():
    img = Image.new("RGB", (W, H), (247, 243, 233))
    d = ImageDraw.Draw(img)
    # Light guilloche so the sample doesn't look like a blank page.
    for k in range(0, W, 6):
        y = H * 0.5 + math.sin(k / 37.0) * H * 0.42
        d.point((k, y), fill=(232, 226, 212))
    for k in range(0, W, 3):
        y = H * 0.5 + math.cos(k / 53.0) * H * 0.3
        d.point((k, y), fill=(236, 230, 216))
    return img


def printed_layout(d):
    d.text((X(0.03), Y(0.04)), "BHARAT SAMPLE BANK", font=font(PRINT_BOLD, 46), fill=(20, 45, 95))
    d.text((X(0.03), Y(0.105)), "SPECIMEN · NOT A VALID INSTRUMENT", font=font(PRINT_BOLD, 22), fill=(190, 40, 40))
    # Date boxes DD MM YYYY
    bx0, by0, bw, bh = X(0.725), Y(0.055), int(X(0.245) / 8), Y(0.085)
    for i in range(8):
        d.rectangle([bx0 + i * bw, by0, bx0 + (i + 1) * bw, by0 + bh], outline=(205, 208, 214), width=2)
    for i, ch in enumerate("DDMMYYYY"):
        d.text((bx0 + i * bw + bw // 2 - 6, by0 + bh + 4), ch, font=font(PRINT, 18), fill=(170, 175, 185))
    # Pay line
    d.text((X(0.03), Y(0.235)), "Pay", font=font(PRINT, 30), fill=PRINTED)
    d.line([X(0.075), Y(0.295), X(0.82), Y(0.295)], fill=RULE, width=2)
    d.text((X(0.84), Y(0.255)), "or Bearer", font=font(PRINT, 26), fill=PRINTED)
    # Rupees lines
    d.text((X(0.03), Y(0.355)), "Rupees", font=font(PRINT, 30), fill=PRINTED)
    d.line([X(0.115), Y(0.415), X(0.71), Y(0.415)], fill=RULE, width=2)
    d.line([X(0.03), Y(0.515), X(0.71), Y(0.515)], fill=RULE, width=2)
    # Figures box
    d.rectangle([X(0.735), Y(0.37), X(0.97), Y(0.51)], outline=(120, 130, 150), width=3)
    d.text((X(0.745), Y(0.395)), "₹", font=font(PRINT_BOLD, 40), fill=PRINTED)
    # Account + signature caption + MICR band
    d.text((X(0.03), Y(0.61)), "A/c No.  3012 4567 8901", font=font(PRINT, 28), fill=PRINTED)
    d.text((X(0.03), Y(0.67)), "SB · Specimen Branch, New Delhi · IFSC BSBK0000123", font=font(PRINT, 20), fill=(140, 145, 155))
    d.line([X(0.64), Y(0.83), X(0.96), Y(0.83)], fill=RULE, width=2)
    d.text((X(0.73), Y(0.845)), "Please sign above", font=font(PRINT, 22), fill=PRINTED)
    d.text((X(0.18), Y(0.915)), "\"001234\"  110002003:  000123\"  29", font=font(MONO, 34), fill=(70, 70, 80))


def hand(d, xy, text, size=64, jitter=True, face=HAND):
    f = font(face, size)
    x, y = xy
    if not jitter:
        d.text((x, y), text, font=f, fill=INK)
        return
    rnd = random.Random(text)
    for word in text.split(" "):
        dy = rnd.randint(-3, 3)
        d.text((x, y + dy), word, font=f, fill=INK)
        x += d.textlength(word + " ", font=f)


def date_digits(d, ddmmyyyy):
    bx0, by0, bw = X(0.725), Y(0.055), int(X(0.245) / 8)
    f = font(DIGITS, 54)
    for i, ch in enumerate(ddmmyyyy):
        d.text((bx0 + i * bw + bw // 2 - 13, by0 + 2), ch, font=f, fill=INK)


def signature(d):
    rnd = random.Random(7)
    pts = []
    x0, y0 = X(0.67), Y(0.74)
    for t in range(0, 220):
        x = x0 + t * 2.4
        y = y0 + math.sin(t / 9.0) * 26 + math.sin(t / 3.1) * 9 - t * 0.12
        pts.append((x, y + rnd.uniform(-1.5, 1.5)))
    d.line(pts, fill=INK, width=5, joint="curve")
    d.line([(X(0.69), Y(0.79)), (X(0.9), Y(0.765))], fill=INK, width=4)


def cheque(name, date, payee, words_l1, words_l2, figures, signed):
    img = paper()
    d = ImageDraw.Draw(img)
    printed_layout(d)
    date_digits(d, date)
    hand(d, (X(0.09), Y(0.205)), payee, 70)
    hand(d, (X(0.125), Y(0.325)), words_l1, 64)
    if words_l2:
        hand(d, (X(0.05), Y(0.425)), words_l2, 64)
    hand(d, (X(0.79), Y(0.385)), figures, 60, jitter=False, face=DIGITS)
    if signed:
        signature(d)
    # A whisper of camera softness so OCR sees something closer to a photo.
    img = img.filter(ImageFilter.GaussianBlur(0.6))
    OUT.mkdir(parents=True, exist_ok=True)
    img.save(OUT / name, "JPEG", quality=90)
    print("wrote", OUT / name)


# ---------------------------------------------------------------- bank slips
# Pakka's own generic slip design (app.pakka.core.cheque.SlipLayout), aspect 2.0.
SW, SH = 2000, 1000


def SX(f):
    return int(f * SW)


def SY(f):
    return int(f * SH)


def slip(name, title, date, holder, account, figures, words, signed, denominations=None):
    img = Image.new("RGB", (SW, SH), (246, 246, 240))
    d = ImageDraw.Draw(img)
    d.text((SX(0.03), SY(0.04)), "BHARAT SAMPLE BANK", font=font(PRINT_BOLD, 42), fill=(20, 45, 95))
    d.text((SX(0.03), SY(0.10)), title + " · SPECIMEN, NOT A VALID FORM", font=font(PRINT_BOLD, 22), fill=(190, 40, 40))
    # Date boxes
    bx0, by0, bw, bh = SX(0.665), SY(0.05), int(SX(0.30) / 8), SY(0.08)
    for i in range(8):
        d.rectangle([bx0 + i * bw, by0, bx0 + (i + 1) * bw, by0 + bh], outline=(190, 195, 205), width=2)
    for i, ch in enumerate("DDMMYYYY"):
        d.text((bx0 + i * bw + bw // 2 - 6, by0 + bh + 4), ch, font=font(PRINT, 18), fill=(170, 175, 185))
    f = font(DIGITS, 50)
    for i, ch in enumerate(date):
        d.text((bx0 + i * bw + bw // 2 - 12, by0 + 2), ch, font=f, fill=INK)
    # Name
    d.text((SX(0.03), SY(0.235)), "Name", font=font(PRINT, 28), fill=PRINTED)
    d.line([SX(0.11), SY(0.30), SX(0.97), SY(0.30)], fill=RULE, width=2)
    hand(d, (SX(0.13), SY(0.205)), holder, 66)
    # Account boxes
    d.text((SX(0.03), SY(0.385)), "A/c No.", font=font(PRINT, 28), fill=PRINTED)
    ax0, ay0, aw, ah = SX(0.14), SY(0.36), int(SX(0.52) / 14), SY(0.10)
    for i in range(14):
        d.rectangle([ax0 + i * aw, ay0, ax0 + (i + 1) * aw, ay0 + ah], outline=(190, 195, 205), width=2)
    f = font(DIGITS, 56)
    for i, ch in enumerate(account):
        d.text((ax0 + i * aw + aw // 2 - 13, ay0 + 4), ch, font=f, fill=INK)
    # Figures box
    d.rectangle([SX(0.71), SY(0.36), SX(0.97), SY(0.46)], outline=(120, 130, 150), width=3)
    d.text((SX(0.72), SY(0.375)), "₹", font=font(PRINT_BOLD, 38), fill=PRINTED)
    hand(d, (SX(0.76), SY(0.365)), figures, 58, jitter=False, face=DIGITS)
    # Words
    d.text((SX(0.03), SY(0.545)), "Rupees (in words)", font=font(PRINT, 26), fill=PRINTED)
    d.line([SX(0.24), SY(0.61), SX(0.97), SY(0.61)], fill=RULE, width=2)
    hand(d, (SX(0.25), SY(0.51)), words, 64)
    # Denominations (deposit) or note (withdrawal); outside every field Pakka reads
    if denominations:
        y = SY(0.68)
        d.text((SX(0.03), y), "Notes", font=font(PRINT_BOLD, 22), fill=PRINTED)
        for k, (note, count) in enumerate(denominations):
            yy = y + 34 + k * 34
            d.text((SX(0.03), yy), f"{note} x", font=font(PRINT, 22), fill=PRINTED)
            d.text((SX(0.12), yy - 6), str(count), font=font(DIGITS, 32), fill=INK)
    else:
        d.text((SX(0.03), SY(0.70)), "Pay to self. Please pay the above amount", font=font(PRINT, 22), fill=PRINTED)
        d.text((SX(0.03), SY(0.74)), "from my account.", font=font(PRINT, 22), fill=PRINTED)
    # Signature
    d.line([SX(0.62), SY(0.87), SX(0.96), SY(0.87)], fill=RULE, width=2)
    d.text((SX(0.70), SY(0.885)), "Please sign above", font=font(PRINT, 22), fill=PRINTED)
    if signed:
        rnd = random.Random(11)
        pts = []
        x0, y0 = SX(0.65), SY(0.79)
        for t in range(0, 200):
            x = x0 + t * 2.4
            y = y0 + math.sin(t / 9.0) * 24 + math.sin(t / 3.1) * 8 - t * 0.1
            pts.append((x, y + rnd.uniform(-1.5, 1.5)))
        d.line(pts, fill=INK, width=5, joint="curve")
    img = img.filter(ImageFilter.GaussianBlur(0.6))
    OUT.mkdir(parents=True, exist_ok=True)
    img.save(OUT / name, "JPEG", quality=90)
    print("wrote", OUT / name)


if __name__ == "__main__":
    cheque("cheque_ok.jpg", "15122026", "Ramesh Traders",
           "Forty Seven Thousand Eight", "Hundred Fifty Only", "47,850/-", True)
    cheque("cheque_mismatch.jpg", "15122026", "Ramesh Traders",
           "Forty Seven Thousand Eight", "Hundred Fifty Only", "47,580/-", True)
    cheque("cheque_stale_unsigned.jpg", "10082026", "Sunita Devi",
           "Twelve Thousand Only", "", "12,000/-", False)
    slip("deposit_ok.jpg", "CASH DEPOSIT SLIP", "15122026", "Ramesh Kumar", "30124567890",
         "60,000/-", "Sixty Thousand Only", True, denominations=[(500, 100), (200, 50)])
    slip("withdrawal_wrong_digit.jpg", "WITHDRAWAL SLIP", "15122026", "Ramesh Kumar", "30124657890",
         "5,000/-", "Five Thousand Only", True)
