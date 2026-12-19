"""Build editable PlantUML sources and local SVG/PNG sequence diagrams."""
from pathlib import Path
from html import escape
import math
import textwrap
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent
DIAGRAMS = []
def add(id, title, uc, participants, events):
    DIAGRAMS.append(dict(id=id, title=title, uc=uc, participants=participants, events=events))
def m(a,b,s): return ('message',a,b,s)
def r(a,b,s): return ('reply',a,b,s)
def note(s): return ('note',s)
def frame(kind,s): return ('frame',kind,s)
def branch(s): return ('else',s)
def end(): return ('end',)
BASE = [('u','Người dùng','actor'),('a','Ứng dụng Android','participant'),('s','Dịch vụ nghiệp vụ','participant'),('d','Cơ sở dữ liệu','database')]
STAFF = [('n','Nhà xe','actor'),('b','Android nhà xe','participant'),('s','Dịch vụ nghiệp vụ','participant'),('d','Cơ sở dữ liệu','database')]
BOTH = [('u','Người dùng','actor'),('a','Android khách','participant'),('s','Dịch vụ nghiệp vụ','participant'),('d','Cơ sở dữ liệu','database'),('b','Android nhà xe','participant'),('n','Nhà xe','actor')]

add('SD01','Đăng ký tài khoản','U01',BASE,[
 m('u','a','Nhập email, mật khẩu, tên, liên hệ'),m('a','a','Kiểm tra định dạng; không lưu mật khẩu vào nháp'),
 m('a','s','Gửi đăng ký'),m('s','d','Tạo tài khoản khách nếu email chưa tồn tại; bảo vệ thông tin xác thực'),
 frame('alt','Thông tin hợp lệ và email chưa được sử dụng'),r('d','s','Tài khoản khách đã tạo'),r('s','a','Đăng ký hoàn tất'),r('a','u','Chuyển tới đăng nhập'),
 branch('Email trùng hoặc dữ liệu sai'),r('d','s','Từ chối tạo tài khoản'),r('s','a','Thông báo lỗi phù hợp'),r('a','u','Cho sửa hoặc chuyển đăng nhập'),end(),
 note('Mất phản hồi: kiểm tra kết quả hoặc thử đăng nhập; không tự tạo tài khoản thứ hai. Nhà xe được cấp tài khoản, khách không tự nâng quyền.')])

add('SD02','Đăng nhập và kiểm tra quyền','C01',BASE,[
 m('u','a','Nhập thông tin đăng nhập'),m('a','s','Yêu cầu xác thực'),m('s','d','Kiểm tra tài khoản, trạng thái và quyền đã cấp'),r('d','s','Kết quả xác thực / quyền'),
 frame('alt','Thông tin hợp lệ; tài khoản được truy cập'),r('s','a','Phiên đăng nhập và quyền'),m('a','a','Lưu phiên an toàn; mở giao diện theo vai trò'),r('a','u','Trở lại tác vụ được phép'),
 branch('Sai thông tin / tài khoản không được truy cập'),r('s','a','Từ chối; không cấp phiên'),r('a','u','Thông báo và cho thử lại'),end(),
 note('Áp dụng tương tự cho Nhà xe. Phiên còn hợp lệ có thể bỏ nhập lại, nhưng mọi thao tác dữ liệu vẫn phải kiểm tra quyền phía máy chủ. Không có mạng thì không tạo phiên hợp lệ giả.')])

add('SD03','Đăng xuất khi có dữ liệu đang xử lý','C02',BASE,[
 m('u','a','Chọn Đăng xuất'),m('a','a','Kiểm tra nháp / mã thao tác chưa rõ kết quả'),r('a','u','Thông báo dữ liệu đang xử lý'),
 frame('alt','Người dùng xác nhận đăng xuất'),m('u','a','Xác nhận'),
 frame('opt','Có kết nối'),m('a','s','Kết thúc phiên hiện tại'),r('s','a','Kết quả kết thúc phiên'),end(),
 m('a','a','Xóa xác thực dùng lại; khóa cache/nháp theo tài khoản'),r('a','u','Trở về màn hình công khai'),
 branch('Người dùng chọn ở lại'),r('a','u','Giữ phiên và tác vụ hiện tại'),end(),
 note('Offline vẫn phải kết thúc phiên cục bộ. Thao tác đã gửi không tự bị hủy: giữ thông tin đối soát được bảo vệ và chỉ phục hồi cho đúng tài khoản gốc; không gửi lại bằng tài khoản mới.')])

add('SD04','Xem và sửa hồ sơ','U02',BASE,[
 m('u','a','Mở hồ sơ'),m('a','s','Lấy hồ sơ của phiên hiện tại'),m('s','d','Đọc hồ sơ theo chủ sở hữu'),r('d','s','Hồ sơ và phiên bản'),r('s','a','Hồ sơ'),r('a','u','Hiển thị tên và liên hệ'),
 m('u','a','Sửa và xác nhận lưu'),m('a','s','Cập nhật hồ sơ kèm phiên bản và mã thao tác'),
 frame('alt','Dữ liệu hợp lệ, quyền và phiên bản đúng'),m('s','d','Lưu phiên bản mới'),r('d','s','Đã lưu'),r('s','a','Hồ sơ mới'),r('a','u','Cập nhật hoàn tất'),
 branch('Dữ liệu sai hoặc đã được sửa ở phiên khác'),r('s','a','Lỗi / yêu cầu tải lại'),r('a','u','Giữ phần nhập; cho rà soát lại'),end(),
 note('Không sửa ngầm thông tin liên hệ trong đơn cũ. Offline: giữ nháp riêng theo tài khoản; không báo đã đồng bộ.')])

add('SD05','Lập, sửa và xóa kế hoạch dự kiến','U03',BASE,[
 m('u','a','Nhập nơi đi/đến; ngày hoặc Chưa biết ngày'),m('a','a','Kiểm tra và lưu nháp theo tài khoản'),
 frame('alt','Có mạng; người dùng chọn lưu'),m('a','s','Tạo/sửa kế hoạch với mã thao tác và phiên bản'),m('s','d','Kiểm tra chủ sở hữu, dữ liệu; lưu kế hoạch'),r('d','s','Mã kế hoạch / phiên bản'),r('s','a','Đã lưu'),r('a','u','Nhu cầu dự kiến — chưa giữ chỗ'),
 branch('Offline'),r('a','u','Đã lưu nháp — chưa đồng bộ'),end(),
 frame('opt','Người dùng xóa kế hoạch và xác nhận'),m('u','a','Xác nhận xóa'),m('a','s','Xóa kế hoạch của mình'),m('s','d','Kiểm tra quyền; đánh dấu xóa'),r('s','a','Đã xóa; đơn đặt chỗ cũ giữ nguyên'),end(),
 note('Khi đã biết ngày: mở tìm chuyến với bộ lọc điền sẵn (SD07). Dữ liệu sai phải sửa trước lưu. Timeout sau gửi: đối soát như SD08, không tạo kế hoạch trùng.')])

add('SD06','Tạo, tham gia và quản lý nhóm','U04, U05, U06',BASE,[
 m('u','a','Chọn thao tác nhóm'),
 frame('alt','Tạo nhóm'),m('u','a','Nhập tên, quê đến, ngày/điểm hẹn'),m('a','s','Tạo nhóm với mã thao tác'),m('s','d','Kiểm tra dữ liệu; tạo nhóm, chủ nhóm, mã mời'),r('s','a','Nhóm và mã mời'),r('a','u','Cho sao chép/chia sẻ mã'),
 branch('Tham gia nhóm'),m('u','a','Nhập mã mời'),m('a','s','Tra thông tin nhóm được phép xem'),r('s','a','Thông tin nhóm và quyền chia sẻ'),m('u','a','Xác nhận tham gia'),m('a','s','Tham gia bằng mã mời'),m('s','d','Kiểm tra nhóm còn mở; thêm thành viên nếu chưa có'),r('s','a','Đã tham gia / đã là thành viên / nhóm đóng'),
 branch('Sửa hoặc đóng/mở nhóm'),m('u','a','Chủ nhóm sửa thông tin'),m('a','s','Cập nhật kèm phiên bản'),m('s','d','Kiểm tra quyền chủ nhóm và phiên bản; lưu lịch sử'),r('s','a','Kết quả hoặc từ chối quyền/xung đột'),
 branch('Rời nhóm'),m('u','a','Xác nhận rời nhóm'),m('a','s','Yêu cầu rời nhóm'),m('s','d','Chỉ xóa thành viên nếu không phải chủ nhóm'),r('s','a','Đã rời / chủ nhóm không được rời trực tiếp'),end(),
 note('Mã sai/nhóm không tồn tại: từ chối, cho nhập lại. Thao tác lặp không tạo trùng. Không làm thay đổi vé; chủ nhóm không mặc định được xem tiền/liên hệ/lịch trình riêng của thành viên.')])

add('SD07','Tìm và xem chi tiết chuyến','U07',BASE,[
 m('u','a','Chọn tuyến và ngày đi'),m('a','a','Kiểm tra tuyến/ngày; không chọn ngày đã qua'),m('a','s','Tìm chuyến công bố theo bộ lọc'),m('s','d','Đọc chuyến phù hợp'),r('d','s','Danh sách chuyến'),r('s','a','Chuyến, giá cơ sở, chỗ và thời điểm cập nhật'),
 frame('alt','Có chuyến phù hợp'),r('a','u','Hiển thị kết quả'),m('u','a','Mở chi tiết'),m('a','s','Lấy chi tiết và chính sách hiện hành'),r('s','a','Điểm đón/trả, giá, hành lý, tiền, đổi/hủy'),r('a','u','Xem và chọn gửi yêu cầu'),
 branch('Không có chuyến'),r('a','u','Cho sửa bộ lọc hoặc lưu kế hoạch'),end(),
 note('Không cần đăng nhập để xem chuyến công bố. Offline chỉ đọc cache có dấu thời gian. Chuyến vừa đóng/hủy/khởi hành không được nhận đơn mới. Chiều quay lại dùng cùng luồng, tạo yêu cầu độc lập.')])

add('SD08','Gửi yêu cầu đặt chỗ và phục hồi mất mạng','U08, U09; EX02, EX03, EX07',BASE,[
 m('u','a','Chọn chuyến, điểm đón/trả, người đi cùng, số chỗ, hành lý'),m('a','a','Kiểm tra theo chính sách; lưu nháp đúng tài khoản'),r('a','u','Xem lại; chưa giữ chỗ'),m('u','a','Gửi yêu cầu'),m('a','a','Tạo và lưu mã thao tác k trước khi gửi'),
 frame('alt','Biết chắc chưa có mạng / chưa gửi'),r('a','u','Chưa gửi; giữ nháp'),
 branch('Có thể gửi tới máy chủ'),m('a','s','Gửi yêu cầu(payload, k, phiên bản chính sách)'),
 frame('critical','Kiểm tra quyền, mã thao tác và ghi đơn nhất quán'),m('s','d','Nếu k đã xử lý: lấy kết quả cũ; nếu mới: kiểm tra chuyến/dữ liệu rồi ghi đơn + k'),r('d','s','Mã yêu cầu cũ/mới hoặc lỗi điều kiện'),end(),
 frame('alt','Dữ liệu/quyền/chuyến không hợp lệ'),r('s','a','Từ chối; không tạo đơn'),r('a','u','Giữ nháp; sửa hoặc chọn chuyến khác'),
 branch('Đã ghi và nhận được phản hồi'),r('s','a','Mã yêu cầu; Chờ nhà xe'),r('a','u','Đã gửi; chưa phải vé'),
 branch('Mất phản hồi: kết quả gửi chưa rõ'),note('Phản hồi không tới ứng dụng. Máy chủ có thể đã cam kết; không được coi timeout là thất bại chắc chắn.'),r('a','u','Chưa xác định kết quả gửi'),m('u','a','Có mạng lại / mở lại ứng dụng'),m('a','s','Tra kết quả theo đúng chủ sở hữu và k'),m('s','d','Đọc kết quả thao tác k'),r('d','s','Đã xử lý / đang xử lý / chưa thấy'),
 frame('alt','Đã xử lý'),r('s','a','Trả kết quả đơn đã ghi'),
 branch('Đang xử lý'),r('s','a','Chờ; tra lại sau, không tạo thao tác mới'),
 branch('Chưa thấy kết quả'),r('s','a','Cho thử lại cùng k'),m('a','s','Gửi lại cùng payload và k'),note('Máy chủ vẫn chống trùng ngay cả nếu lần gửi trước tới muộn. Payload thay đổi phải được xử lý như phiên bản/thao tác mới sau đối soát.'),end(),end(),end(),
 note('Không giảm sức chứa ở luồng này. Sửa đơn chưa xác nhận phải làm mất hiệu lực phần duyệt/báo giá bị ảnh hưởng; đơn đã xác nhận chuyển quy trình đổi SD14.')])

add('SD09','Duyệt nhu cầu, báo giá và khách đồng ý','N02, N03, N04, U10',BOTH,[
 m('n','b','Mở danh sách / chi tiết yêu cầu'),m('b','s','Lấy yêu cầu trong phạm vi được giao'),m('s','d','Lọc quyền trước khi đọc dữ liệu'),r('s','b','Người, chỗ, hành lý và phiên bản'),m('n','b','Duyệt khả năng nhận chỗ và hành lý'),m('b','s','Gửi kết quả duyệt kèm phiên bản'),
 frame('alt','Cần sửa hoặc không thể đáp ứng'),m('s','d','Lưu phản hồi cần điều chỉnh/từ chối và lý do'),r('s','b','Đã ghi; chưa xác nhận chỗ'),
 branch('Có thể đáp ứng'),m('s','d','Lưu phần hành lý chấp nhận'),m('n','b','Nhập phí, điều kiện tiền và gửi báo giá'),m('b','s','Gửi báo giá đầy đủ với mã thao tác'),m('s','d','Kiểm tra phiên bản; lưu báo giá q, Chờ khách'),r('s','b','Đã gửi báo giá; chưa thu tiền / giữ chỗ'),end(),
 m('u','a','Mở/làm mới yêu cầu'),m('a','s','Lấy phản hồi và báo giá'),r('s','a','Phiên bản q và các khoản phí/điều kiện'),
 frame('alt','Có báo giá đầy đủ; khách đồng ý'),m('u','a','Đồng ý phiên bản q'),m('a','s','Ghi đồng ý(q, mã thao tác)'),
 frame('alt','q còn hiện hành, dữ liệu hợp lệ'),m('s','d','Lưu đồng ý đúng q; Chờ điều kiện xác nhận'),r('s','a','Bước tiếp theo theo chính sách tiền'),
 branch('q đã bị thay thế hoặc đơn đổi trạng thái'),r('s','a','Từ chối đồng ý cũ; tải bản mới'),end(),
 branch('Khách cần sửa / phí còn chưa xác định'),m('u','a','Gửi yêu cầu làm rõ hoặc điều chỉnh'),m('a','s','Ghi phản hồi; không ghi đồng ý tổng cuối'),m('s','d','Lưu phản hồi để nhà xe xử lý lại'),
 branch('Khách chưa quyết định'),r('a','u','Giữ Chờ khách; không tự đồng ý'),end(),
 note('Nhân viên/khách xem cập nhật khi tải lại; không có push ngầm. Duyệt chỗ ở đây chỉ đánh giá khả năng, chưa phân bổ chỗ. Thay báo giá không ghi đè lịch sử đã đồng ý.')])

add('SD10','Khai báo chuyển tiền và xác nhận thực nhận','U11, N05',BOTH,[
 m('u','a','Xem người nhận và điều kiện thanh toán'),note('Chuyển tiền thực hiện bên ngoài ứng dụng; demo dùng dữ liệu giả. Không gọi cổng thanh toán, không giữ tiền nền tảng.'),m('u','a','Nhập số tiền, thời điểm, tham chiếu; gửi khai báo'),m('a','s','Khai báo tiền với mã thao tác'),m('s','d','Kiểm tra quyền; lưu Chờ kiểm tra, chưa tăng tiền đã nhận'),r('s','a','Đã nhận khai báo; chưa xác nhận chỗ'),
 m('n','b','Mở yêu cầu/khai báo'),m('b','s','Lấy hồ sơ đối soát theo quyền'),r('s','b','Tổng, đã nhận, còn trả và khai báo'),note('Nhân viên kiểm tra khoản tiền thực nhận ngoài ứng dụng trước khi xác nhận.'),
 frame('alt','Đã xác minh khoản nhận'),m('n','b','Xác nhận tiền thực nhận và tham chiếu'),m('b','s','Ghi nhận giao dịch với mã thao tác'),
 frame('critical','Chống ghi trùng giao dịch và cập nhật số dư'),m('s','d','Kiểm tra quyền thu; tham chiếu, số tiền, số dư; ghi giao dịch một lần'),r('d','s','Kết quả đã ghi / bản ghi cũ / cần đối soát'),end(),r('s','b','Tiền đã nhận; chỗ giữ nguyên'),
 branch('Chưa xác minh hoặc dữ liệu không khớp'),m('n','b','Ghi cần bổ sung / tiếp tục kiểm tra'),m('b','s','Lưu kết quả đối soát; không cộng tiền'),m('s','d','Cập nhật hồ sơ chờ kiểm tra'),end(),
 m('u','a','Làm mới yêu cầu'),m('a','s','Lấy trạng thái tiền'),r('s','a','Đã nhận, còn phải trả hoặc khoản thừa'),
 note('Tiền tới sau hủy/hết chỗ vẫn phải được ghi và đối soát, không tự khôi phục vé. Tiền mặt hợp lệ dùng cùng bước ghi thực nhận. Timeout: đối soát như SD08; không yêu cầu chuyển tiền lần nữa.')])

add('SD11','Xác nhận chỗ và chống vượt sức chứa','N06, N07',STAFF,[
 m('n','b','Xem khách, chuyến, số chỗ, hành lý, giá và tiền'),m('n','b','Chọn Xác nhận chỗ'),m('b','s','Xác nhận(đơn, phiên bản, mã thao tác k)'),
 frame('critical','Một giao dịch kiểm tra và phân bổ chỗ'),m('s','d','Đọc/khóa dữ liệu liên quan; kiểm tra quyền và k'),
 frame('alt','k đã hoàn tất'),r('d','s','Trả xác nhận trước đó; không trừ chỗ nữa'),
 branch('k mới'),m('s','d','Kiểm tra trạng thái chuyến/đơn, q đã đồng ý, hành lý, điều kiện tiền và chỗ còn lại'),
 frame('alt','Tất cả điều kiện đạt'),m('s','d','Ghi xác nhận + phân bổ chỗ + kết quả k + lịch sử; COMMIT'),r('d','s','Mã xác nhận và số chỗ mới'),
 branch('Thiếu điều kiện hoặc hết chỗ'),m('s','d','Không phân bổ; kết thúc giao dịch không có xác nhận mới'),r('d','s','Lý do không đạt'),end(),end(),end(),
 frame('alt','Có xác nhận hợp lệ'),r('s','b','Chỗ đã xác nhận; tiền còn trả hiển thị riêng'),r('b','n','Xác nhận hoàn tất'),
 branch('Không đạt'),r('s','b','Nêu điều kiện còn thiếu; chỗ giữ nguyên'),r('b','n','Duyệt/đồng ý/kiểm tra tiền hoặc đổi chuyến'),end(),
 note('Hai phiên cùng lấy chỗ cuối: chỉ một giao dịch được cam kết; giao dịch còn lại phải kiểm tra trên dữ liệu mới. Đã thu tiền mà hết chỗ: giữ bản ghi tiền và chuyển xử lý đổi/hoàn.'),
 note('Không gọi N07 rồi chờ thao tác khác mới trừ chỗ. Trả khi lên xe có thể đạt điều kiện tiền dù chưa thu đủ. Timeout sau COMMIT phải tra cùng k, không trừ chỗ lần hai.')])

add('SD12','Cập nhật chuyến và khách tra cứu vé','N08, U12',BOTH,[
 m('n','b','Nhập thay đổi giờ/điểm đón, chậm, sự cố hoặc trạng thái'),m('b','s','Gửi cập nhật kèm phiên bản và mã thao tác'),m('s','d','Kiểm tra quyền, trạng thái; lưu dữ liệu mới và lịch sử'),
 frame('alt','Cập nhật hợp lệ'),r('s','b','Đã lưu cùng người và thời điểm'),
 branch('Phiên bản cũ / chuyển trạng thái sai / thiếu quyền'),r('s','b','Từ chối; tải dữ liệu mới để rà soát'),end(),
 m('u','a','Mở Chuyến của tôi / làm mới'),m('a','s','Lấy danh sách hoặc chi tiết của mình'),m('s','d','Kiểm tra chủ sở hữu; đọc đơn, tiền, hành lý, cập nhật'),r('d','s','Dữ liệu theo quyền'),
 frame('alt','Có kết nối và được phép xem'),r('s','a','Trạng thái riêng từng phần, lịch sử, bước tiếp theo'),r('a','u','Vé chỉ khi đã xác nhận; giờ cập nhật rõ'),
 branch('Không tải được dữ liệu mới'),m('a','a','Đọc cache theo đúng tài khoản nếu có'),r('a','u','Ngoại tuyến; dữ liệu cập nhật lần cuối hoặc chưa có cache'),end(),
 note('Chưa biết giờ đến phải ghi Chưa xác định. Không coi mở app là khách đã đọc tin trước đó. Khởi hành ngăn đơn/xác nhận mới; kết thúc phục vụ không tự ghi đã thu/hoàn đủ tiền. Hủy chuyến xem SD16.')])

add('SD13','Khách đề nghị hủy và nhà xe xử lý','U13, N09',BOTH,[
 m('u','a','Chọn Hủy; đọc chính sách và nhập lý do'),m('a','s','Gửi đề nghị hủy với mã thao tác'),m('s','d','Kiểm tra chủ sở hữu/trạng thái; bảo đảm chỉ một đề nghị đang xử lý'),r('s','a','Mã đề nghị Chờ xử lý; chỗ cũ chưa mất'),
 m('n','b','Mở đề nghị'),m('b','s','Lấy đơn, chính sách, giao dịch tiền'),r('s','b','Hồ sơ theo quyền'),m('n','b','Tính phí/hoàn theo chính sách áp dụng'),
 frame('opt','Có điều kiện/phí mới chưa được khách chấp thuận'),m('b','s','Lưu phương án Chờ khách; chưa hủy chỗ'),m('u','a','Mở và xem phương án'),m('a','s','Lấy phương án; gửi phản hồi phiên bản hiện hành'),r('s','a','Đã ghi đồng ý / yêu cầu sửa'),end(),
 frame('alt','Từ chối đề nghị theo chính sách'),m('n','b','Từ chối kèm lý do'),m('b','s','Ghi quyết định từ chối'),m('s','d','Kết thúc đề nghị; giữ chỗ và tiền'),
 branch('Đủ căn cứ, điều kiện đã được đồng ý; chấp nhận hủy'),m('n','b','Xác nhận hủy'),m('b','s','Chốt hủy(đề nghị, phiên bản, k)'),
 frame('critical','Hủy chỗ và nghĩa vụ tiền nhất quán'),m('s','d','Kiểm tra lại quyền, trạng thái, k, số dư; hủy đơn và giải phóng chỗ còn hiệu lực đúng một lần'),m('s','d','Ghi phí, số phải hoàn/còn trả và lịch sử; COMMIT'),r('d','s','Kết quả hủy hoặc xung đột'),end(),r('s','b','Kết quả; chưa ghi đã hoàn tiền'),
 branch('Chưa đủ chính sách / khách chưa đồng ý phương án mới'),m('b','s','Ghi cần làm rõ; giữ Chờ xử lý'),end(),
 m('u','a','Làm mới yêu cầu'),m('a','s','Lấy kết quả đổi/hủy và tiền'),r('s','a','Kết quả + tình trạng hoàn tiền riêng'),
 note('Đơn chưa từng xác nhận không được cộng trả chỗ. Chỗ đã giải phóng khi nhà xe hủy chuyến không được cộng lại. Giao dịch tiền mới/xử lý đồng thời phải kiểm tra lại; timeout dùng k. Hoàn tiền thực hiện riêng tại SD15.')])

add('SD14','Đổi chuyến và giữ chỗ cũ tới khi chốt','U13, N09; N03, N04, U10, N07',BOTH,[
 m('u','a','Gửi đề nghị đổi chuyến/ngày/người/chỗ/đồ'),m('a','s','Tạo đề nghị đổi với mã thao tác'),m('s','d','Lưu đề nghị; giữ đơn/chỗ cũ'),r('s','a','Chờ nhà xe; chỗ cũ còn hiệu lực'),
 m('n','b','Chọn phương án chuyến thay thế, duyệt nhu cầu và lập giá'),m('b','s','Gửi phương án + báo giá phiên bản q'),m('s','d','Lưu trong hồ sơ đổi, không ghi đè thỏa thuận cũ'),
 m('u','a','Mở, đọc và đồng ý q'),m('a','s','Đồng ý phương án q hiện hành'),m('s','d','Lưu đồng ý và điều kiện trả thêm/chênh lệch'),note('Nếu cần trả thêm, xử lý và xác nhận tiền qua SD10. Chưa thu đủ theo điều kiện thì chưa chốt đổi.'),
 m('n','b','Chốt đổi'),m('b','s','Chốt thay thế(đơn cũ, phương án q, k)'),
 frame('critical','Đổi hai đơn và phân bổ tiền trong một giao dịch'),m('s','d','Kiểm tra lại quyền, k, đơn cũ, q, hành lý, tiền và sức chứa chuyến mới'),
 frame('alt','Đủ điều kiện và còn chỗ mới'),m('s','d','Giải phóng chỗ cũ + xác nhận đơn thay thế + liên kết hai đơn'),m('s','d','Phân bổ tiền/ghi chênh lệch có tham chiếu; lưu k và COMMIT'),r('d','s','Mã xác nhận mới, nghĩa vụ tiền mới'),
 branch('Hết chỗ / thiếu tiền / q lỗi thời / lỗi ghi'),m('s','d','Không cam kết thay thế; giữ nguyên chỗ cũ còn hiệu lực'),r('d','s','Lý do chưa thể đổi'),end(),end(),r('s','b','Kết quả chốt hoặc cần xử lý lại'),
 m('u','a','Mở/làm mới kết quả'),m('a','s','Lấy đơn cũ, đơn thay thế và tiền'),r('s','a','Trạng thái nhất quán; không có hai khoản thu trùng'),
 note('Nếu khách không đồng ý hoặc chưa đủ chính sách: giữ đề nghị chờ/từ chối, không chốt. Hoàn và chuyển tiền sang đơn mới phải dùng chung số dư; không dùng một khoản tiền hai lần. Timeout phải tra cùng k.')])

add('SD15','Ghi nhận hoàn tiền thủ công','N10',STAFF,[
 m('n','b','Mở hồ sơ có nghĩa vụ hoàn tiền'),m('b','s','Lấy số phải hoàn, đã hoàn, còn hoàn và phân bổ tiền'),m('s','d','Kiểm tra quyền; đọc số dư hiện hành'),r('s','b','Thông tin đối soát'),
 frame('alt','Chưa thực hiện hoàn bên ngoài'),m('n','b','Ghi chú tiến độ'),m('b','s','Lưu ghi chú; giữ Chờ xử lý'),
 branch('Đã hoàn và có thông tin đối soát'),note('Demo dùng giao dịch giả lập. Nhân viên kiểm tra người nhận, số tiền và tham chiếu trước khi ghi đã hoàn.'),m('n','b','Nhập số thực hoàn, người nhận, thời điểm, tham chiếu'),m('b','s','Ghi nhận hoàn tiền với mã thao tác k'),
 frame('critical','Chống hoàn trùng và vượt số dư'),m('s','d','Kiểm tra quyền, k/tham chiếu, số dư chung với khoản chuyển sang đơn thay thế'),
 frame('alt','Hợp lệ và chưa ghi'),m('s','d','Ghi hoàn, cập nhật số đã hoàn/còn hoàn và lịch sử; COMMIT'),r('d','s','Hoàn một phần / đã hoàn đủ'),
 branch('Cùng giao dịch đã ghi'),r('d','s','Kết quả cũ; không cộng lần hai'),
 branch('Sai người nhận / vượt số dư / xung đột'),r('d','s','Không ghi xác nhận thường; cần đối soát'),end(),end(),r('s','b','Kết quả và số dư hiện hành'),end(),
 note('Hai nhân viên cùng xử lý phải kiểm tra số dư trong giao dịch. Khoản đã hoàn thừa bên ngoài cần hồ sơ sự cố/điều chỉnh có thẩm quyền, không che số âm. Timeout không phải lý do chuyển lại tiền. Không tác động lại sức chứa.')])

add('SD16','Quản lý chuyến và hủy chuyến từ nhà xe','N01',STAFF,[
 m('n','b','Chọn tạo/sửa/đóng bán/hủy chuyến'),
 frame('alt','Tạo hoặc sửa chuyến'),m('n','b','Nhập tuyến, giờ, điểm đón, sức chứa, giá, chính sách'),m('b','s','Lưu với phiên bản và mã thao tác'),m('s','d','Kiểm tra quyền/dữ liệu; không giảm sức chứa dưới lượng xác nhận'),
 frame('alt','Đủ điều kiện công bố'),m('s','d','Lưu chuyến và phiên bản chính sách, lịch sử'),r('s','b','Chuyến được công bố'),
 branch('Chưa đủ hoặc dữ liệu sai'),r('s','b','Cho lưu nháp hoặc sửa lỗi; không nhận đơn mới trên nháp'),end(),
 branch('Đóng bán'),m('b','s','Đóng nhận đơn mới'),m('s','d','Ghi đóng bán; giữ các chỗ đã xác nhận'),r('s','b','Đã đóng bán'),
 branch('Hủy chuyến'),m('b','s','Lấy tác động: đơn, chỗ và tiền liên quan'),r('s','b','Danh sách/số lượng ảnh hưởng theo quyền'),m('n','b','Nhập lý do, xem lại và xác nhận'),m('b','s','Hủy chuyến với mã thao tác k'),
 frame('critical','Hủy chuyến và các chỗ liên quan nhất quán trong MVP'),m('s','d','Kiểm tra quyền, phiên bản, k; ngừng nhận/xác nhận mới'),m('s','d','Hủy chỗ còn hiệu lực đúng một lần; lưu cập nhật và hồ sơ xử lý tiền/đổi'),m('s','d','Lưu kết quả k và COMMIT; chưa ghi đã hoàn tiền'),r('d','s','Kết quả hủy'),end(),r('s','b','Đã hủy; các khoản tiền chờ xử lý phù hợp'),end(),
 note('Hủy lỗi trước COMMIT: không để dữ liệu nửa hủy; timeout sau COMMIT tra cùng k. Đây là phương án giao dịch cho quy mô demo; triển khai lớn cần thiết kế tác vụ có tiến trình và khả năng tiếp tục an toàn.'),
 note('Khách thấy thay đổi khi mở/làm mới (SD12); đổi/hoàn qua SD14/SD15 theo chính sách. Sửa giá cơ sở không ghi đè báo giá đã đồng ý; sửa giờ/điểm đón phải có lịch sử cập nhật.')])

add('SD17','Liên hệ và chia sẻ chuyến qua Android','U14',[
 ('u','Người dùng','actor'),('a','Ứng dụng Android','participant'),('c','Dữ liệu chuyến được phép xem','participant'),('o','Ứng dụng hệ điều hành','participant')],[
 m('u','a','Chọn Liên hệ hoặc Chia sẻ'),m('a','c','Đọc thông tin đang được phép xem'),r('c','a','Chuyến / liên hệ / thời điểm cập nhật'),
 frame('alt','Liên hệ'),m('u','a','Chọn số nhà xe hoặc nhập số người thân'),m('a','a','Kiểm tra số điện thoại'),m('a','o','Mở trình quay số với số đã chọn'),r('o','u','Hiển thị số; người dùng tự quyết định gọi'),
 branch('Chia sẻ'),m('a','a','Tạo tóm tắt; bỏ tài chính và dữ liệu khách khác'),r('a','u','Cho xem trước nội dung'),m('u','a','Xác nhận chia sẻ'),m('a','o','Mở bảng chia sẻ Android'),r('o','u','Chọn ứng dụng/người nhận hoặc hủy'),end(),
 frame('opt','Không có ứng dụng hệ điều hành phù hợp'),r('a','u','Thông báo; cho sao chép số/nội dung an toàn'),end(),
 note('Không gọi/gửi tự động, không yêu cầu danh bạ/vị trí cho luồng này. Số sai phải sửa trước khi mở trình gọi. Cache ngoại tuyến có dấu thời gian; mở trình gọi/bảng chia sẻ không chứng minh gọi/gửi thành công.')])

# One event model generates all formats; no remote rendering or project data upload.
FONT_DIR = Path('C:/Windows/Fonts')
INK, MUTED, BORDER = '#17324D', '#52647A', '#A3B3C4'
SCALE = 1.5
def font(size, bold=False):
    return ImageFont.truetype(str(FONT_DIR / ('arialbd.ttf' if bold else 'arial.ttf')), round(size*SCALE))

class Canvas:
    def __init__(self,w,h):
        self.w,self.h=w,h
        self.im=Image.new('RGB',(round(w*SCALE),round(h*SCALE)),'white')
        self.d=ImageDraw.Draw(self.im)
        self.svg=[f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">','<rect width="100%" height="100%" fill="white"/>']
    def line(self, pts, color=BORDER, dash=False, arrow=False, width=1.4):
        for (x1,y1),(x2,y2) in zip(pts,pts[1:]):
            dist=math.hypot(x2-x1,y2-y1)
            if dash and dist:
                for t in range(0,math.ceil(dist),12):
                    a=t/dist;b=min(t+6,dist)/dist
                    self.d.line(((x1+(x2-x1)*a)*SCALE,(y1+(y2-y1)*a)*SCALE,(x1+(x2-x1)*b)*SCALE,(y1+(y2-y1)*b)*SCALE), fill=color,width=round(width*SCALE))
            else:self.d.line(tuple(v*SCALE for p in [(x1,y1),(x2,y2)] for v in p),fill=color,width=round(width*SCALE))
        ds=' stroke-dasharray="6 6"' if dash else ''
        self.svg.append(f'<polyline points="{" ".join(f"{x},{y}" for x,y in pts)}" fill="none" stroke="{color}" stroke-width="{width}"{ds}/>')
        if arrow:
            x1,y1=pts[-2];x2,y2=pts[-1];a=math.atan2(y2-y1,x2-x1)
            self.line([(x2-10*math.cos(a-.5),y2-10*math.sin(a-.5)),(x2,y2),(x2-10*math.cos(a+.5),y2-10*math.sin(a+.5))],color,width=width)
    def rect(self,x,y,w,h,fill=None,stroke=BORDER):
        self.d.rectangle((x*SCALE,y*SCALE,(x+w)*SCALE,(y+h)*SCALE),fill=fill,outline=stroke,width=2)
        self.svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{fill or "none"}" stroke="{stroke}"/>')
    def text(self,x,y,lines,size=17,color=INK,bold=False,anchor='middle',bg=False):
        if isinstance(lines,str):lines=[lines]
        for i,t in enumerate(lines):
            yy=y+i*(size+6)
            if bg:
                bb=self.d.textbbox((x*SCALE,yy*SCALE),t,font=font(size,bold),anchor='mm')
                self.d.rectangle((bb[0]-4,bb[1]-2,bb[2]+4,bb[3]+2),fill='white')
                tw=(bb[2]-bb[0])/SCALE
                self.svg.append(f'<rect x="{x-tw/2-3}" y="{yy-size/2-2}" width="{tw+6}" height="{size+6}" fill="white"/>')
            self.d.text((x*SCALE,yy*SCALE),t,font=font(size,bold),fill=color,anchor='mm' if anchor=='middle' else 'lm')
            self.svg.append(f'<text x="{x}" y="{yy}" text-anchor="{anchor}" dominant-baseline="central" font-family="Arial, sans-serif" font-size="{size}" font-weight="{700 if bold else 400}" fill="{color}">{escape(t)}</text>')
    def save(self,stem):
        (OUT/(stem+'.svg')).write_text('\n'.join(self.svg+['</svg>']),encoding='utf-8')
        self.im.save(OUT/(stem+'.png'))

def wrap(s, px, size=17):
    f=font(size)
    lines=[]; current=''
    for word in s.split():
        trial=(current+' '+word).strip()
        if f.getlength(trial)/SCALE>px and current:lines.append(current);current=word
        else:current=trial
    if current:lines.append(current)
    return lines

def render(diag):
    ps=diag['participants']; n=len(ps);w=330*(n-1)+260
    xs={p[0]:130+i*330 for i,p in enumerate(ps)}
    layout=[];y=230;counter=0;stack=[]
    for ev in diag['events']:
        kind=ev[0]
        depth=len(stack)
        if kind in ('message','reply'):
            _,a,b,s=ev;assert a in xs and b in xs
            counter+=1;label=f'{counter}. {s}'
            space=abs(xs[b]-xs[a])-24 if a!=b else 245
            ls=wrap(label,space);height=28+len(ls)*23+(25 if a==b else 0)
        elif kind=='note':ls=wrap(ev[1],w-160);height=28+len(ls)*23
        elif kind=='frame':
            ls=wrap(ev[1]+' ['+ev[2]+']',w-150);height=24+len(ls)*23;stack.append(len(layout))
        elif kind=='else':
            depth=len(stack)-1
            ls=wrap('else ['+ev[1]+']',w-150);height=24+len(ls)*23
        else:
            assert kind=='end' and stack
            ls=[];height=20
            start=stack.pop();layout[start]['bottom']=y+height
        layout.append(dict(ev=ev,y=y,ls=ls,height=height,depth=depth));y+=height
    assert not stack
    c=Canvas(w,y+65)
    c.text(w/2,36,diag['id']+' — '+diag['title'],25,bold=True)
    c.text(w/2,74,'Sequence diagram · '+diag['uc']+' · Thiết kế logic MVP',17,color=MUTED)
    for id,label,typ in ps:
        x=xs[id];c.line([(x,192),(x,y+18)],dash=True)
        c.rect(x-112,117,224,75,fill='#EAF2FA' if typ!='actor' else '#EDF8F2',stroke=INK)
        c.text(x,135,'«'+('actor' if typ=='actor' else 'database' if typ=='database' else 'participant')+'»',13,color=MUTED)
        c.text(x,158,wrap(label,210,17),17,bold=True)
    for it in layout:
        ev,yy,ls=it['ev'],it['y'],it['ls'];kind=ev[0]
        fx=36+it['depth']*16
        if kind=='frame':c.rect(fx,yy,w-2*fx,it['bottom']-yy,stroke='#6E8299')
        if kind in ('frame','else'):
            if kind=='else':c.line([(fx,yy),(w-fx,yy)],dash=True)
            c.rect(fx+1,yy+1,w-2*fx-2,it['height']-4,fill='#F0F4F8',stroke='#F0F4F8')
            c.text(fx+17,yy+20,ls,17,bold=True,anchor='start')
        elif kind=='note':
            c.rect(55,yy+3,w-110,it['height']-8,fill='#FFF8E7',stroke='#D7C38A')
            c.text(w/2,yy+19,ls,17,color='#625328')
        elif kind in ('message','reply'):
            _,a,b,_=ev;x1,x2=xs[a],xs[b];ly=yy+12;ay=yy+len(ls)*23+12
            if a==b:
                c.text(x1+125,ly,ls,17,bg=True)
                c.line([(x1,ay),(x1+60,ay),(x1+60,ay+23),(x1,ay+23)],INK,kind=='reply',True)
            else:
                c.text((x1+x2)/2,ly,ls,17,bg=True)
                c.line([(x1,ay),(x2,ay)],INK,kind=='reply',True)
    c.text(w/2,y+43,'Đọc từ trên xuống · Nét đứt: phản hồi · alt/opt: nhánh điều kiện · critical: xử lý nhất quán',15,color=MUTED)
    stem=diag['id'].lower();c.save(stem)
    pu=['@startuml','hide footbox','skinparam defaultFontName Arial','skinparam shadowing false','skinparam sequenceMessageAlign center','skinparam maxMessageSize 220','autonumber',f'title {diag["id"]} — {diag["title"]}']
    for id,label,typ in ps:pu.append(f'{typ} "{label}" as {id}')
    for ev in diag['events']:
        if ev[0] in ('message','reply'):pu.append(f'{ev[1]} {"-->" if ev[0]=="reply" else "->"} {ev[2]} : {ev[3]}')
        elif ev[0]=='note':pu.extend([f'note over {ps[0][0]}, {ps[-1][0]}',textwrap.fill(ev[1],100),'end note'])
        elif ev[0]=='frame':pu.append(f'{ev[1]} {ev[2]}')
        elif ev[0]=='else':pu.append('else '+ev[1])
        else:pu.append('end')
    pu.append('@enduml');(OUT/(stem+'.puml')).write_text('\n'.join(pu)+'\n',encoding='utf-8')
    return w,y+65

if __name__=='__main__':
    dimensions=[]
    for diag in DIAGRAMS:
        dimensions.append(render(diag))
        print(diag['id'],dimensions[-1])
    index=['# Sequence diagrams — Các luồng ứng dụng Android đặt vé xe khách','',
      'Bộ 17 sơ đồ bao phủ 26 use case trong [đặc tả](../../USE_CASE_SPECIFICATION.md), dựa trên [PRD](../../PRD.md). Mỗi sơ đồ có ảnh PNG, bản vector SVG và mã PlantUML chỉnh sửa được. Đây là thiết kế logic đề xuất, chưa phải API hoặc kiến trúc đã triển khai.','',
      '## Cách đọc và phạm vi','',
      '- Đọc tương tác từ trên xuống; đường đứng là lifeline. Mũi tên nét đứt là phản hồi; mũi tên quay lại chính lifeline là xử lý nội bộ.',
      '- `alt` thể hiện các nhánh loại trừ nhau; `opt` chỉ chạy khi điều kiện đúng; `critical` đánh dấu đoạn phải xử lý nhất quán. Tính nguyên tử, chống trùng và rollback phải được hiện thực ở dịch vụ/cơ sở dữ liệu, không tự có chỉ vì ký hiệu UML.',
      '- Ứng dụng Android khách và Android nhà xe là hai giao diện theo vai trò của cùng sản phẩm; không bắt buộc hai APK. Dịch vụ nghiệp vụ và cơ sở dữ liệu là các thành phần logic, chưa chốt framework/backend.',
      '- Mỗi thao tác ghi dùng mã thao tác duy nhất theo chủ sở hữu và payload. Mọi đường ghi phải kiểm tra quyền, dữ liệu, phiên bản, chống lặp và lưu lịch sử; sơ đồ giản lược một số phản hồi kỹ thuật lặp lại.',
      '- Phiên hết hạn: đăng nhập lại, kiểm tra quyền/trạng thái rồi người dùng chủ động tiếp tục. Sai quyền: từ chối phía máy chủ; không có dữ liệu trả về ngoài phạm vi. Lỗi trước commit không để trạng thái một phần; mất phản hồi sau gửi phải đối soát theo SD08.',
      '- SD08 mô tả phục hồi dùng chung cho thao tác ghi ở các sơ đồ khác. Không tự gửi lại tiền hoặc hoàn tiền bên ngoài chỉ vì timeout.',
      '- Khách tải cập nhật khi mở/làm mới; không thêm push, cổng thanh toán thật, giữ chỗ tạm, chọn ghế hay GPS ngoài MVP. Người dùng có thể hủy thao tác trước gửi mà không phát sinh thay đổi máy chủ.',
      '- Một số điều kiện/ngoại lệ được ghi bằng note để tránh sơ đồ quá lớn. Chi tiết chuẩn tắc vẫn nằm trong đặc tả use case; không tuyên bố đã vẽ riêng mọi tổ hợp lỗi.',
      '', '## Danh mục','', '| Sơ đồ | Use case | Tệp |','|---|---|---|']
    for g in DIAGRAMS:
        s=g['id'].lower();index.append(f'| {g["id"]} — {g["title"]} | {g["uc"]} | [PNG]({s}.png) · [SVG]({s}.svg) · [PlantUML]({s}.puml) |')
    index+=['','## Các sơ đồ','']
    for g in DIAGRAMS:index += [f'### {g["id"]} — {g["title"]}','',f'![{g["title"]}]({g["id"].lower()}.png)','']
    index+=['## Chỉnh sửa và dựng lại','','`build_sequences.py` dùng một mô hình sự kiện để xuất đồng thời PNG, SVG và PlantUML. Chạy bằng Python có Pillow và font Arial trên Windows. PlantUML có thể dựng bố cục khác nhưng cùng thông điệp và nhánh. Không cần tải dữ liệu dự án lên dịch vụ dựng ảnh bên ngoài.','']
    (OUT/'README.md').write_text('\n'.join(index),encoding='utf-8')
    nav=''.join(f'<a href="#{g["id"]}">{g["id"]} · {escape(g["title"])}</a>' for g in DIAGRAMS)
    sections=''.join(f'<section id="{g["id"]}"><h2>{g["id"]} · {escape(g["title"])}</h2><p>{escape(g["uc"])} · <a href="{g["id"].lower()}.svg">SVG</a> · <a href="{g["id"].lower()}.png">PNG</a> · <a href="{g["id"].lower()}.puml">PlantUML</a></p><img loading="lazy" src="{g["id"].lower()}.svg" alt="{escape(g["title"])}"></section>' for g in DIAGRAMS)
    (OUT/'index.html').write_text('<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Sequence diagrams — Về Quê</title><style>body{margin:0;font:16px Arial;color:#17324d;background:#f3f6fa}aside{position:fixed;inset:0 auto 0 0;width:280px;padding:24px;overflow:auto;box-sizing:border-box;background:#fff;border-right:1px solid #d8e1eb}aside a{display:block;padding:9px 0;color:#245a89;text-decoration:none}main{margin-left:280px;padding:30px}section{background:white;padding:22px;margin:24px 0;border:1px solid #d8e1eb;scroll-margin-top:20px}img{width:100%;height:auto}p{line-height:1.6}a{color:#245a89}@media(max-width:800px){aside{position:static;width:auto}main{margin:0;padding:16px}}@media print{aside{display:none}main{margin:0;padding:0}section{break-before:page;border:0;padding:0}}</style><aside><h2>17 sequence diagrams</h2>'+nav+'</aside><main><h1>Các luồng ứng dụng đặt vé xe khách</h1><p>Thiết kế logic MVP · 26 use case · Luồng chính, thay thế và ngoại lệ trọng yếu. Mở ảnh SVG để phóng to. Xem README để biết quy ước, giả định và phạm vi.</p>'+sections+'</main></html>',encoding='utf-8')
    # Contact sheet for visual review of every delivered diagram.
    thumbw=340; cells=[]
    for g in DIAGRAMS:
        im=Image.open(OUT/(g['id'].lower()+'.png'));im.thumbnail((thumbw,850))
        cells.append((g['id'],im.copy()))
    cols=4;cellh=900;sheet=Image.new('RGB',(cols*(thumbw+20),math.ceil(len(cells)/cols)*cellh),'#e9eef4');dr=ImageDraw.Draw(sheet)
    for i,(id,im) in enumerate(cells):
        x=(i%cols)*(thumbw+20);y=(i//cols)*cellh
        dr.text((x+10,y+5),id,fill='black');sheet.paste(im,(x+10,y+30))
    sheet.save(OUT/'review-contact-sheet.png')
