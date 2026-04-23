package re.homework.service;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import re.homework.entity.Order;
import re.homework.entity.Product;
//BEGIN TRANSACTION
//    ↓
//Lấy Product
//    ↓
//Check stock
//    ↓
//Nếu hết → throw
//    ↓
//Trừ stock
//    ↓
//Tạo Order
//    ↓
//COMMIT
//    ↓
//Nếu conflict → retry / báo lỗi
public class ServiceManagement {
    SessionFactory getSessionFactory;
    public void buyProduct(Long productId, int quantity) {
        Session session = getSessionFactory.openSession();
        Transaction tx = null;

        try {
            tx = session.beginTransaction();

            Product product = session.find(Product.class, productId);

            if (product == null) {
                throw new RuntimeException("Sản phẩm không tồn tại");
            }

            if (product.getStock() < quantity) {
                throw new RuntimeException("Hết hàng");
            }


            product.setStock(product.getStock() - quantity);
            session.merge(product);


            Order order = new Order();
            order.setProductId(productId);
            order.setQuantity(quantity);

            session.persist(order);

            tx.commit();

        } catch (org.hibernate.StaleObjectStateException e) {
            if (tx != null) tx.rollback();
            System.out.println("Hệ thống đang bận, vui lòng thử lại sau");

        } catch (Exception e) {
            if (tx != null) tx.rollback();
            System.out.println(e.getMessage());

        } finally {
            session.close();
        }
    }
}
//Phần 1 – Phân tích bài toán Flash Sale (Concurrency & Isolation Level)
//
//Trong hệ thống Flash Sale, nhiều người dùng có thể đồng thời thực hiện thao tác mua hàng trong cùng một thời điểm.
// Nghiệp vụ yêu cầu hệ thống phải kiểm tra tồn kho, nếu còn hàng thì tạo đơn và trừ kho ngay lập tức, nếu không thì
// thông báo “Hết hàng”.
//
//Dữ liệu đầu vào của hệ thống bao gồm productId và quantity (số lượng muốn mua). Kết quả mong đợi là:
//
//Nếu đủ hàng: tạo mới một bản ghi Order và giảm số lượng tồn kho (stock) của Product
//Nếu không đủ hàng: trả về thông báo “Hết hàng”
//Nếu xảy ra tranh chấp dữ liệu: trả về thông báo “Hệ thống đang bận, vui lòng thử lại sau”
//
//Tuy nhiên, trong môi trường có nhiều luồng (multi-thread), hệ thống dễ gặp phải hiện tượng race condition.
// Cụ thể, khi hai hoặc nhiều luồng cùng đọc dữ liệu tồn kho tại cùng một thời điểm, chúng có thể cùng nhận được giá trị
// giống nhau trước khi bất kỳ luồng nào kịp cập nhật lại dữ liệu.
//
//Ví dụ: sản phẩm chỉ còn 1 đơn vị trong kho. Hai luồng A và B cùng đọc stock = 1. Cả hai đều thấy đủ điều kiện để mua và
// tiếp tục trừ kho xuống 0, đồng thời tạo đơn hàng. Kết quả là hệ thống ghi nhận 2 đơn hàng thành công trong khi thực tế
// chỉ có 1 sản phẩm, dẫn đến tình trạng bán lố (over-selling).
//
//Nguyên nhân chính của vấn đề này là do hệ thống không có cơ chế kiểm soát đồng thời (concurrency control), cụ thể là thiếu:
//
//Cơ chế khóa dữ liệu (locking)
//Hoặc kiểm soát phiên bản dữ liệu (versioning)
//Hoặc mức cô lập giao dịch (isolation level) phù hợp
//
//Để giải quyết vấn đề, có thể áp dụng cơ chế Optimistic Locking bằng cách sử dụng trường @Version trong entity Product.
// Khi nhiều transaction cùng cập nhật một bản ghi, Hibernate sẽ kiểm tra giá trị version. Nếu version đã bị thay đổi bởi
// transaction khác, transaction hiện tại sẽ bị thất bại và ném ra exception. Nhờ đó, hệ thống ngăn chặn được việc nhiều
// luồng cùng ghi đè dữ liệu và tránh được tình trạng bán lố.
//
//Ngoài ra, toàn bộ quá trình kiểm tra tồn kho, trừ kho và tạo đơn hàng phải được đặt trong cùng một transaction để đảm bảo
// tính atomicity (tính nguyên tử), tức là hoặc tất cả các bước cùng thành công, hoặc tất cả đều bị rollback khi có lỗi xảy ra.
//
//Tóm lại, bài toán Flash Sale đòi hỏi phải xử lý đúng vấn đề đồng thời bằng cách kết hợp transaction và cơ chế locking
// hoặc versioning, nếu không hệ thống sẽ dễ dàng gặp lỗi nghiêm trọng về dữ liệu như over-selling.