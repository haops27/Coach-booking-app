"""Render readable domain ERDs. Full schema remains in DBML, Mermaid and SQL."""
from pathlib import Path
import importlib.util, math, re, heapq
from html import escape
import build_database as model

ROOT=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('seqcanvas',ROOT.parent/'diagrams'/'sequence'/'build_sequences.py')
mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
C=mod.Canvas
VIEWS=[
 ('erd-overview','ERD tổng quan nghiệp vụ',[
  'users','bookings','quotes','quote_acceptances',
  'operators','trips','seat_allocations','change_requests',
  'payment_receipts','fund_postings','refund_obligations','refund_payments'],4),
 ('erd-identity-planning','Tài khoản, quyền, kế hoạch và nhóm',[
  'operators','operator_staff','users',
  'trips','trip_staff','travel_plans',
  'locations','travel_groups','group_members'],3),
 ('erd-travel','Tuyến, chuyến và chính sách',[
  'locations','routes','operators',
  'trip_stops','trips','trip_policies',
  'trip_updates'],3),
 ('erd-booking','Yêu cầu, hành lý và xác nhận chỗ',[
  'trips','bookings','seat_allocations',
  'passengers','booking_revisions','luggage_items',
  'quotes','booking_reviews','luggage_decisions'],3),
 ('erd-quote-change','Phiên bản báo giá và đổi/hủy',[
  'booking_revisions','bookings','change_requests',
  'booking_reviews','quotes','change_proposals',
  'quote_lines','quote_acceptances'],3),
 ('erd-money','Ghi nhận tiền, chuyển đơn và hoàn tiền',[
  'payment_claims','bookings','charge_entries',
  'payment_receipts','fund_postings','refund_obligations',
  'change_requests','refund_payments'],3),
 ('erd-operations','Đối soát thao tác và lịch sử',[
  'users','operation_requests','audit_events'],3)
]

OVERVIEW_FIELDS={
 'users':['id','auth_subject','email_normalized','display_name','status'],
 'bookings':['id','owner_id','trip_id','current_revision_id','current_quote_id','status'],
 'trips':['id','operator_id','route_id','departure_at','sellable_capacity','status'],
 'quotes':['id','booking_id','revision_id','version_no','total_vnd','prepay_vnd','status'],
 'seat_allocations':['id','booking_id','trip_id','revision_id','seat_count','status'],
 'payment_receipts':['id','operator_id','original_booking_id','amount_vnd','dedupe_reference'],
 'fund_postings':['id','receipt_id','booking_id','delta_vnd','kind','movement_key','refund_payment_id'],
 'refund_obligations':['id','booking_id','change_request_id','authorized_vnd','status'],
 'refund_payments':['id','obligation_id','amount_vnd','dedupe_reference'],
 'change_requests':['id','booking_id','kind','accepted_proposal_id','status'],
 'change_proposals':['id','change_request_id','replacement_booking_id','replacement_quote_id','version_no','accepted_at'],
 'operator_staff':['id','operator_id','user_id','scope','can_review','can_receive_money','can_refund','status']}

def render(stem,title,names,cols):
    cw,ch,gx,gy=370,290,170,140
    w=100+cols*cw+(cols-1)*gx
    pos={name:(50+(i%cols)*(cw+gx),150+(i//cols)*(ch+gy)) for i,name in enumerate(names)}
    edges=[e for e in model.RELS if e['parent'] in names and e['child'] in names and e['parent']!=e['child']]
    # Con trỏ current_* and actor audit fields are in the dictionary/full ERD.
    edges=[e for e in edges if not e['field'].startswith('current_') and e['field'] not in {'created_by','confirmed_by','reviewed_by','submitted_by','accepted_by','resolved_by','requested_by','authorized_by','claimed_by','corrects_update_id','accepted_proposal_id'}]
    rows=math.ceil(len(names)/cols);bottom=150+rows*(ch+gy)-gy
    legendcols=2;legendrows=math.ceil(len(edges)/legendcols)
    h=bottom+160+legendrows*38
    c=C(w,h);c.text(w/2,37,title,27,bold=True)
    c.text(w/2,80,'PK: khóa chính · FK: khóa ngoại · ?: cho phép NULL · 1 / 0..1 / 0..N: số lượng tại mỗi đầu quan hệ',16)
    c.text(w/2,112,'Thuộc tính tiêu biểu; xem từ điển dữ liệu và ERD đầy đủ để có mọi trường, FK vai trò và con trỏ phiên bản.',15,color=mod.MUTED)
    ports={}
    for e in edges:
        for t in (e['parent'],e['child']):ports[t]=ports.get(t,0)+1
    used={t:0 for t in names}
    palette=['#346A9C','#8A5A83','#2D7A6B','#8D6B37']
    blocked=set()
    for bx,by in pos.values():
        for xx in range(bx,bx+cw+1,10):
            for yy in range(by,by+ch+1,10):blocked.add((xx,yy))
    congestion={}
    def route(start,goal):
        # Orthogonal path through gutters; never run a relationship through a table.
        queue=[(0,0,start,None)];scores={(start,None):0};prev={};last=None
        while queue:
            _,cost,at,direction=heapq.heappop(queue)
            if cost>scores.get((at,direction),1e12):continue
            if at==goal:last=(at,direction);break
            for nd,(dx,dy) in enumerate(((10,0),(-10,0),(0,10),(0,-10))):
                nxt=(at[0]+dx,at[1]+dy)
                if nxt in blocked or not (10<=nxt[0]<=w-10 and 130<=nxt[1]<=bottom+20):continue
                nc=cost+1+(0.35 if direction is not None and direction!=nd else 0)+congestion.get(nxt,0)*0.55
                key=(nxt,nd)
                if nc<scores.get(key,1e12):
                    scores[key]=nc;prev[key]=(at,direction)
                    h=(abs(nxt[0]-goal[0])+abs(nxt[1]-goal[1]))/10
                    heapq.heappush(queue,(nc+h,nc,nxt,nd))
        assert last is not None,(start,goal)
        points=[]
        while last in prev:points.append(last[0]);last=prev[last]
        points.append(start);points.reverse()
        for pt in points:congestion[pt]=congestion.get(pt,0)+1
        simple=[points[0]]
        for j in range(1,len(points)-1):
            a,b,z=points[j-1:j+2]
            if (a[0]==b[0]==z[0]) or (a[1]==b[1]==z[1]):continue
            simple.append(b)
        simple.append(points[-1]);return simple
    for i,e in enumerate(edges):
        p,q=e['parent'],e['child'];px,py=pos[p];qx,qy=pos[q]
        used[p]+=1;used[q]+=1
        yp=py+70+round(used[p]*170/(ports[p]+1)/10)*10;yq=qy+70+round(used[q]*170/(ports[q]+1)/10)*10
        color=palette[i%4]
        if px==qx:
            x1=px+cw if px+cw+gx<w else px;x2=x1
        elif px<qx:
            x1=px+cw;x2=qx
        else:
            x1=px;x2=qx+cw
        start=(x1+(10 if x1==px+cw else -10),yp)
        goal=(x2+(10 if x2==qx+cw else -10),yq)
        pts=[(x1,yp)]+route(start,goal)+[(x2,yq)]
        c.line(pts,color=color,width=1.7)
        parent_card='0..1' if e['nullable'] else '1'
        child_card='0..1' if f'UNIQUE ({e["field"]})' in model.TABLES[q]['checks'] else '0..N'
        # Cards next to endpoints; R-number distinguishes multiple edges and links to legend.
        dx1=30 if x1==px+cw else -30;dx2=30 if x2==qx+cw else -30
        c.text(x1+dx1,yp-10,parent_card,12,color=color,bg=True)
        c.text(x2+dx2,yq+10,child_card,12,color=color,bg=True)
        segments=list(zip(pts,pts[1:]))
        s1,s2=max(segments,key=lambda ab:abs(ab[0][0]-ab[1][0])+abs(ab[0][1]-ab[1][1]))
        c.text((s1[0]+s2[0])/2,(s1[1]+s2[1])/2,f'R{i+1:02}',12,color=color,bg=True)
    groups={'identity':'#E8F1FA','planning':'#EAF6ED','travel':'#E8F6F5','booking':'#EEF0FD','quote':'#F4EDFA','change':'#FFF3DF','money':'#FCEDED','operations':'#EDF1F5'}
    for name in names:
        t=model.TABLES[name];x,y=pos[name]
        c.rect(x,y,cw,ch,fill='white',stroke='#536C86');c.rect(x,y,cw,39,fill=groups[t['group']],stroke='#536C86')
        c.text(x+cw/2,y+20,name,20,bold=True)
        fields=OVERVIEW_FIELDS.get(name)
        if not fields:
            cs=t['columns'];preferred=[z['name'] for z in cs if z['name']=='id' or z['name'] in model.MAP.get(name,{})]
            preferred +=[z['name'] for z in cs if z['name'] not in preferred and z['name'] not in {'created_at','updated_at'}]
            fields=preferred[:8]
        for j,f in enumerate(fields):
            z=next(z for z in t['columns'] if z['name']==f)
            key='PK' if f=='id' else 'FK' if f in model.MAP.get(name,{}) else '  '
            null='?' if f!='id' and 'NOT NULL' not in z['extra'] else ''
            c.text(x+14,y+60+j*24,f'{key}  {f}{null}',16,anchor='start')
        c.text(x+cw/2,y+ch-14,f'{len(t["columns"])} trường · {t["group"]}',13,color=mod.MUTED)
    c.text(55,bottom+40,'Danh sách quan hệ trong góc nhìn này (Rxx trên đường nối):',17,bold=True,anchor='start')
    for i,e in enumerate(edges):
        col=i%2;row=i//2
        label=f'R{i+1:02}  {e["parent"]}.id — {e["child"]}.{e["field"]}'
        c.text(55+col*(w/2),bottom+80+row*38,label,13,anchor='start')
    c.text(w/2,h-20,'Thiết kế MVP · FK ghép và ràng buộc tổng hợp xem schema.postgresql.sql / DATABASE_DESIGN.md',14,color=mod.MUTED)
    # Canvas saves relative to its module OUT; redirect to this package.
    mod.OUT=ROOT;c.save(stem)
    return h

if __name__=='__main__':
    model.write_models()
    for stem,title,names,cols in VIEWS:print(stem,render(stem,title,names,cols))
    md=['# ERD — Cơ sở dữ liệu ứng dụng đặt vé xe khách','','[Thiết kế chi tiết](DATABASE_DESIGN.md) · [Từ điển dữ liệu](DATA_DICTIONARY.md) · [DDL PostgreSQL](schema.postgresql.sql) · [DBML](schema.dbml) · [Mermaid đầy đủ](erd-full.mmd) · [Trang xem](index.html)','',
        'Bản tổng quan lược bớt các bảng hỗ trợ. Các góc nhìn chi tiết cùng nhau bao phủ 33 bảng; mỗi hộp chỉ hiện thuộc tính tiêu biểu. FK audit/người thao tác, FK con trỏ phiên bản và quan hệ tự tham chiếu được liệt kê đầy đủ trong mô hình nguồn/từ điển, không vẽ lặp để giảm rối. Các số 1, 0..1, 0..N ghi số lượng ở đầu quan hệ tương ứng; không dùng đường nối để diễn tả thứ tự thao tác.','']
    for stem,title,_,_ in VIEWS:
        md += ['## '+title,'',f'[PNG]({stem}.png) · [SVG]({stem}.svg)','',f'![{title}]({stem}.png)','']
    (ROOT/'ERD.md').write_text('\n'.join(md),encoding='utf-8')
    nav=''.join(f'<a href="#{stem}">{escape(title)}</a>' for stem,title,_,_ in VIEWS)
    sections=''.join(f'<section id="{stem}"><h2>{escape(title)}</h2><p><a href="{stem}.svg">Mở SVG để phóng to</a> · <a href="{stem}.png">PNG</a></p><img src="{stem}.svg" alt="{escape(title)}"></section>' for stem,title,_,_ in VIEWS)
    html='<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>ERD — Về Quê</title><style>body{margin:0;background:#f3f6fa;color:#17324d;font:16px Arial}aside{position:fixed;left:0;top:0;bottom:0;width:250px;padding:24px;box-sizing:border-box;background:#fff;border-right:1px solid #cad6e3;overflow:auto}aside a{display:block;padding:10px 0}a{color:#246493}main{margin-left:250px;padding:28px}section{background:white;padding:22px;margin:24px 0;border:1px solid #d9e1eb}img{width:100%;height:auto}p{line-height:1.6}@media(max-width:800px){aside{position:static;width:auto}main{margin:0;padding:16px}}</style><aside><h2>ERD · 33 bảng</h2>'+nav+'<hr><a href="DATABASE_DESIGN.md">Thiết kế</a><a href="DATA_DICTIONARY.md">Từ điển</a><a href="schema.postgresql.sql">SQL</a><a href="schema.dbml">DBML</a></aside><main><h1>Thiết kế cơ sở dữ liệu</h1><p>Phạm vi MVP · Người dùng và Nhà xe. Một hệ thống dữ liệu dùng chung; Android giữ nháp/cache riêng. Bản tổng quan và các góc nhìn chỉ hiện thuộc tính tiêu biểu. Xem mô hình nguồn để có mọi trường và khóa ngoại.</p>'+sections+'</main></html>'
    (ROOT/'index.html').write_text(html,encoding='utf-8')
