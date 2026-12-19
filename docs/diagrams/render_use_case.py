"""Render the MVP UML use-case overview to SVG and PNG, using Pillow for PNG."""
from pathlib import Path
from html import escape
from math import atan2, cos, sin, pi
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent
W, H = 1600, 1490
SCALE = 2
img = Image.new('RGB', (W*SCALE, H*SCALE), 'white')
d = ImageDraw.Draw(img)
svg = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">', '<rect width="100%" height="100%" fill="white"/>']
INK, MUTED, LINE = '#172B4D', '#526176', '#94A3B8'

def font(size, bold=False):
    return ImageFont.truetype('C:/Windows/Fonts/' + ('arialbd.ttf' if bold else 'arial.ttf'), size*SCALE)

def text(x,y,lines,size=19,color=INK,bold=False):
    if isinstance(lines,str): lines=lines.split('\n')
    step=size*1.3
    for i,t in enumerate(lines):
        yy=y+(i-(len(lines)-1)/2)*step
        d.text((x*SCALE, yy*SCALE),t,font=font(size,bold),fill=color,anchor='mm')
        svg.append(f'<text x="{x}" y="{yy}" text-anchor="middle" dominant-baseline="central" font-family="Arial, sans-serif" font-size="{size}" font-weight="{700 if bold else 400}" fill="{color}">{escape(t)}</text>')

def line(points,color=LINE,width=1.3,dashed=False,arrow=False):
    for (x1,y1),(x2,y2) in zip(points,points[1:]):
        if dashed:
            length=((x2-x1)**2+(y2-y1)**2)**.5
            for start in range(0,int(length),12):
                a=start/length; b=min(start+7,length)/length
                d.line(((x1+(x2-x1)*a)*SCALE,(y1+(y2-y1)*a)*SCALE,(x1+(x2-x1)*b)*SCALE,(y1+(y2-y1)*b)*SCALE),fill=color,width=max(1,round(width*SCALE)))
        else:
            d.line((x1*SCALE,y1*SCALE,x2*SCALE,y2*SCALE),fill=color,width=max(1,round(width*SCALE)))
    pts=' '.join(f'{x},{y}' for x,y in points)
    dash=' stroke-dasharray="7 5"' if dashed else ''
    svg.append(f'<polyline points="{pts}" fill="none" stroke="{color}" stroke-width="{width}"{dash}/>')
    if arrow:
        x1,y1=points[-2]; x2,y2=points[-1]; a=atan2(y2-y1,x2-x1)
        line([(x2-12*cos(a-pi/6),y2-12*sin(a-pi/6)),(x2,y2),(x2-12*cos(a+pi/6),y2-12*sin(a+pi/6))],color,width)

def rect(x,y,w,h,fill='white',stroke=LINE):
    d.rectangle((x*SCALE,y*SCALE,(x+w)*SCALE,(y+h)*SCALE),fill=fill,outline=stroke,width=2)
    svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{fill}" stroke="{stroke}"/>')

def ellipse(x,y,label,w=282,h=72,color='#EFF6FF'):
    d.ellipse(((x-w/2)*SCALE,(y-h/2)*SCALE,(x+w/2)*SCALE,(y+h/2)*SCALE),fill=color,outline=INK,width=2)
    svg.append(f'<ellipse cx="{x}" cy="{y}" rx="{w/2}" ry="{h/2}" fill="{color}" stroke="{INK}"/>')
    text(x,y,label,18)

def actor(x,y,label):
    d.ellipse(((x-17)*SCALE,(y-83)*SCALE,(x+17)*SCALE,(y-49)*SCALE),outline=INK,width=4)
    svg.append(f'<circle cx="{x}" cy="{y-66}" r="17" fill="white" stroke="{INK}" stroke-width="2"/>')
    for pts in [[(x,y-49),(x,y+8)],[(x-35,y-25),(x+35,y-25)],[(x,y+8),(x-28,y+52)],[(x,y+8),(x+28,y+52)]]:
        line(pts,INK,2)
    text(x,y+80,label,23,bold=True)

text(800,47,'USE CASE DIAGRAM',30,bold=True)
text(800,86,'Ứng dụng Android đặt vé xe khách · Phạm vi MVP',21,color=MUTED)
rect(220,135,1160,1180,stroke=INK)
text(800,164,'HỆ THỐNG ĐẶT VÉ XE KHÁCH',21,bold=True)

users=[
('Đăng ký /\nquản lý hồ sơ',330),
('Lập / sửa\nkế hoạch dự kiến',430),
('Tạo / tham gia / quản lý\nnhóm cùng quê',530),
('Tìm và xem\nchi tiết chuyến',630),
('Gửi yêu cầu\nđặt chỗ',730),
('Xem và phản hồi\nbáo giá',830),
('Khai báo\nđã chuyển tiền',930),
('Xem yêu cầu, vé\nvà cập nhật chuyến',1030),
('Yêu cầu đổi / hủy\nvà xem kết quả',1130),
('Liên hệ / chia sẻ\nthông tin chuyến',1230),
]
operators=[
('Quản lý chuyến, giá\nvà chính sách',330),
('Xem danh sách /\nchi tiết yêu cầu',430),
('Duyệt chỗ yêu cầu\nvà hành lý',530),
('Lập / gửi\nbáo giá',630),
('Xác nhận\ntiền đã nhận',730),
('Xác nhận chỗ',830),
('Cập nhật giờ đi, điểm đón\nvà tình trạng chuyến',930),
('Xử lý yêu cầu\nđổi / hủy',1030),
('Ghi nhận hoàn tiền\nthủ công',1130),
]

for label,y in users: line([(145,725),(329,y)])
for label,y in operators: line([(1455,725),(1271,y)])
line([(110,667),(110,225),(659,225)])
line([(1490,667),(1490,225),(941,225)])
for label,y in users: ellipse(470,y,label)
for label,y in operators: ellipse(1130,y,label,color='#ECFDF5')
ellipse(800,225,'Đăng nhập / đăng xuất',color='#F1F5F9')

ellipse(800,730,'Khai báo người đi cùng,\nsố chỗ và hành lý',w=238,h=84,color='#F8FAFC')
line([(611,730),(681,730)],INK,1.5,True,True)
text(647,705,'«include»',14)

ellipse(800,930,'Kiểm tra sức chứa\nvà điều kiện xác nhận',w=238,h=84,color='#F8FAFC')
line([(989,830),(951,830),(951,930),(919,930)],INK,1.5,True,True)
text(860,850,'«include»',15)
line([(909,850),(944,850)],MUTED,1)

actor(110,750,'Người dùng')
actor(1490,750,'Nhà xe')

text(800,1062,['Điều kiện xác nhận:', 'Đồng ý báo giá hiện hành;', 'hành lý và điều kiện tiền đã đạt;', 'kiểm tra lại chỗ còn khả dụng.'],15,color=MUTED)
text(1130,1220,['Nhà xe gồm chủ xe / nhân viên', 'được cấp quyền theo chuyến.'],16,color=MUTED)

line([(245,1360),(305,1360)],INK,1.6)
text(454,1360,'Liên kết actor – use case',17,color=MUTED)
line([(775,1360),(835,1360)],INK,1.5,True,True)
text(1085,1360,'«include»: chức năng bắt buộc được bao gồm',17,color=MUTED)
text(800,1412,'Mỗi chiều được đặt bằng một yêu cầu riêng. Gửi yêu cầu chưa đồng nghĩa có vé.',18,color=INK)
text(800,1445,'Tự khai chuyển tiền chưa phải xác nhận đã nhận tiền. Hoàn tiền được ghi nhận thủ công.',17,color=MUTED)

svg.append('</svg>')
(OUT/'use-case-mvp.svg').write_text('\n'.join(svg),encoding='utf-8')
img.save(OUT/'use-case-mvp.png')
print('Created use-case-mvp.svg and use-case-mvp.png')
