-- Cấu trúc cơ sở dữ liệu (không có dữ liệu) của hệ thống quản lý bán hàng trong siêu thị.
-- Chạy: mysql -u root -p < database/schema.sql
CREATE DATABASE IF NOT EXISTS quan_ly_sieu_thi CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE quan_ly_sieu_thi;


/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `chi_tiet_hoa_don` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ma_hoa_don` bigint NOT NULL,
  `ma_mat_hang` bigint NOT NULL,
  `so_luong` int NOT NULL,
  `gia_tai_thoi_diem` double DEFAULT NULL,
  `gia_von_tai_thoi_diem` double DEFAULT NULL,
  `ma_lo_hang` bigint DEFAULT NULL,
  `thue_suat` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `fk_cthd_mat_hang` (`ma_mat_hang`),
  KEY `idx_cthd_invoice` (`ma_hoa_don`),
  KEY `fk_cthd_lo_hang` (`ma_lo_hang`),
  CONSTRAINT `fk_cthd_hoa_don` FOREIGN KEY (`ma_hoa_don`) REFERENCES `hoa_don` (`ma_hoa_don`) ON DELETE CASCADE,
  CONSTRAINT `fk_cthd_lo_hang` FOREIGN KEY (`ma_lo_hang`) REFERENCES `lo_hang` (`ma_lo_hang`),
  CONSTRAINT `fk_cthd_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `chi_tiet_phieu_nhap` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ma_phieu_nhap` bigint NOT NULL,
  `ma_mat_hang` bigint NOT NULL,
  `so_luong` int NOT NULL,
  `gia_nhap` decimal(18,2) NOT NULL,
  `ngay_san_xuat` date DEFAULT NULL,
  `han_su_dung` date DEFAULT NULL,
  `so_luong_da_nhan` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `fk_ctpn_phieu` (`ma_phieu_nhap`),
  KEY `fk_ctpn_product` (`ma_mat_hang`),
  CONSTRAINT `fk_ctpn_phieu` FOREIGN KEY (`ma_phieu_nhap`) REFERENCES `phieu_nhap` (`ma_phieu_nhap`),
  CONSTRAINT `fk_ctpn_product` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `de_xuat_nha_cung_cap` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ten_nha_cung_cap` varchar(150) NOT NULL,
  `so_dien_thoai` varchar(30) DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `dia_chi` varchar(255) DEFAULT NULL,
  `nguoi_de_xuat` varchar(50) NOT NULL,
  `thoi_gian_de_xuat` datetime NOT NULL,
  `trang_thai` varchar(20) NOT NULL,
  `nguoi_xu_ly` varchar(50) DEFAULT NULL,
  `thoi_gian_xu_ly` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `hoa_don` (
  `ma_hoa_don` bigint NOT NULL AUTO_INCREMENT,
  `ma_khach_hang` bigint DEFAULT NULL,
  `thoi_gian_thanh_toan` datetime DEFAULT NULL,
  `tong_tien` double DEFAULT NULL,
  `diem_thuong_cong` int DEFAULT NULL,
  `diem_thuong_dung` int NOT NULL DEFAULT '0',
  `phuong_thuc_thanh_toan` varchar(20) NOT NULL DEFAULT 'TIEN_MAT',
  `tien_khach_tra` double DEFAULT NULL,
  `tien_thua` double DEFAULT NULL,
  `ma_thu_ngan` bigint DEFAULT NULL,
  `da_huy` tinyint(1) NOT NULL DEFAULT '0',
  `ngay_huy` datetime DEFAULT NULL,
  `nguoi_huy` bigint DEFAULT NULL,
  `ly_do_huy` varchar(500) DEFAULT NULL,
  `ma_giao_dich` varchar(50) DEFAULT NULL,
  `giam_gia_khuyen_mai` double DEFAULT NULL,
  `khuyen_mai_ap_dung` varchar(500) DEFAULT NULL,
  `ma_giam_gia` varchar(30) DEFAULT NULL,
  `tien_thue` double DEFAULT NULL,
  `tien_chuyen_khoan` double DEFAULT NULL,
  `tien_no` double DEFAULT NULL,
  PRIMARY KEY (`ma_hoa_don`),
  UNIQUE KEY `uk_hoa_don_ma_giao_dich` (`ma_giao_dich`),
  KEY `fk_hoa_don_khach_hang` (`ma_khach_hang`),
  KEY `idx_hoa_don_ngay` (`thoi_gian_thanh_toan`),
  KEY `fk_hoa_don_nguoi_huy` (`nguoi_huy`),
  KEY `fk_hoa_don_thu_ngan` (`ma_thu_ngan`),
  CONSTRAINT `fk_hoa_don_khach_hang` FOREIGN KEY (`ma_khach_hang`) REFERENCES `khach_hang` (`ma_khach_hang`),
  CONSTRAINT `fk_hoa_don_nguoi_huy` FOREIGN KEY (`nguoi_huy`) REFERENCES `tai_khoan` (`id`),
  CONSTRAINT `fk_hoa_don_thu_ngan` FOREIGN KEY (`ma_thu_ngan`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `khach_hang` (
  `ma_khach_hang` bigint NOT NULL AUTO_INCREMENT,
  `so_cmnd` varchar(13) NOT NULL,
  `ho_ten` varchar(40) NOT NULL,
  `ngay_sinh` date DEFAULT NULL,
  `dia_chi` varchar(255) DEFAULT NULL,
  `email` varchar(100) DEFAULT NULL,
  `so_dien_thoai` varchar(15) DEFAULT NULL,
  `loai_khach_hang` varchar(50) DEFAULT NULL,
  `diem_thuong` int DEFAULT '0',
  `da_xoa_luc` datetime DEFAULT NULL,
  PRIMARY KEY (`ma_khach_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `lo_hang` (
  `ma_lo_hang` bigint NOT NULL AUTO_INCREMENT,
  `ma_mat_hang` bigint NOT NULL,
  `ma_phieu_nhap` bigint NOT NULL,
  `ngay_san_xuat` date DEFAULT NULL,
  `han_su_dung` date DEFAULT NULL,
  `gia_nhap` decimal(18,2) NOT NULL,
  `so_luong_ban_dau` int NOT NULL,
  `so_luong_con_lai` int NOT NULL,
  PRIMARY KEY (`ma_lo_hang`),
  KEY `fk_lo_hang_receipt` (`ma_phieu_nhap`),
  KEY `idx_lo_hang_fefo` (`ma_mat_hang`,`han_su_dung`,`ma_lo_hang`),
  CONSTRAINT `fk_lo_hang_product` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`),
  CONSTRAINT `fk_lo_hang_receipt` FOREIGN KEY (`ma_phieu_nhap`) REFERENCES `phieu_nhap` (`ma_phieu_nhap`),
  CONSTRAINT `ck_lo_hang_quantity` CHECK (((`so_luong_ban_dau` >= 0) and (`so_luong_con_lai` >= 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE IF NOT EXISTS `danh_muc` (
  `ma_danh_muc` bigint NOT NULL AUTO_INCREMENT,
  `ten_danh_muc` varchar(80) NOT NULL,
  `mo_ta` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`ma_danh_muc`),
  UNIQUE KEY `uk_danh_muc_ten` (`ten_danh_muc`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `mat_hang` (
  `ma_mat_hang` bigint NOT NULL AUTO_INCREMENT,
  `ten_mat_hang` varchar(150) NOT NULL,
  `loai_mat_hang` varchar(50) DEFAULT NULL,
  `ma_danh_muc` bigint DEFAULT NULL,
  `ma_vach` varchar(50) DEFAULT NULL,
  `don_vi_tinh` varchar(20) NOT NULL DEFAULT 'cái',
  `ban_theo_can` tinyint(1) NOT NULL DEFAULT '0',
  `don_vi_lon` varchar(20) DEFAULT NULL,
  `he_so_quy_doi` int DEFAULT NULL,
  `gia_ban_goc` double NOT NULL,
  `hang_san_xuat` varchar(255) DEFAULT NULL,
  `ngay_san_xuat` date DEFAULT NULL,
  `han_su_dung` date DEFAULT NULL,
  `gia_khuyen_mai` double DEFAULT NULL,
  `thoi_gian_bat_dau_km` datetime DEFAULT NULL,
  `thoi_gian_ket_thuc_km` datetime DEFAULT NULL,
  `quantity_in_stock` int NOT NULL DEFAULT '0',
  `da_xoa_luc` datetime DEFAULT NULL,
  `thue_suat` int DEFAULT NULL,
  PRIMARY KEY (`ma_mat_hang`),
  UNIQUE KEY `uk_mat_hang_ma_vach` (`ma_vach`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `nha_cung_cap` (
  `ma_nha_cung_cap` bigint NOT NULL AUTO_INCREMENT,
  `ten_nha_cung_cap` varchar(150) NOT NULL,
  `so_dien_thoai` varchar(30) DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `dia_chi` varchar(255) DEFAULT NULL,
  `da_xoa_luc` datetime DEFAULT NULL,
  PRIMARY KEY (`ma_nha_cung_cap`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `password_reset` (
  `account_id` bigint NOT NULL,
  `token_hash` char(64) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  PRIMARY KEY (`account_id`),
  UNIQUE KEY `uk_password_reset_token_hash` (`token_hash`),
  CONSTRAINT `fk_password_reset_token_account` FOREIGN KEY (`account_id`) REFERENCES `tai_khoan` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `phieu_nhap` (
  `ma_phieu_nhap` bigint NOT NULL AUTO_INCREMENT,
  `ma_nha_cung_cap` bigint NOT NULL,
  `ma_nguoi_tao` bigint NOT NULL,
  `ngay_tao` datetime NOT NULL,
  `ngay_nhan` datetime DEFAULT NULL,
  `trang_thai` varchar(20) NOT NULL,
  `tong_tien_nhap` decimal(18,2) NOT NULL,
  `ngay_giao_du_kien` date DEFAULT NULL,
  `dieu_khoan_thanh_toan` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`ma_phieu_nhap`),
  KEY `fk_phieu_nhap_ncc` (`ma_nha_cung_cap`),
  KEY `fk_phieu_nhap_user` (`ma_nguoi_tao`),
  CONSTRAINT `fk_phieu_nhap_ncc` FOREIGN KEY (`ma_nha_cung_cap`) REFERENCES `nha_cung_cap` (`ma_nha_cung_cap`),
  CONSTRAINT `fk_phieu_nhap_user` FOREIGN KEY (`ma_nguoi_tao`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `tai_khoan` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ten_dang_nhap` varchar(50) NOT NULL,
  `mat_khau` varchar(100) NOT NULL,
  `vai_tro` varchar(20) NOT NULL,
  `dang_hoat_dong` tinyint(1) NOT NULL DEFAULT '1',
  `ho_ten` varchar(120) DEFAULT NULL,
  `so_dien_thoai` varchar(30) DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `ngay_tao` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `dang_nhap_lan_cuoi` datetime DEFAULT NULL,
  `da_xoa_luc` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tai_khoan_ten_dang_nhap` (`ten_dang_nhap`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Kho hàng: phiếu kiểm kho, xuất hủy, xuất dùng nội bộ
CREATE TABLE IF NOT EXISTS `phieu_kho` (
  `ma_phieu_kho` bigint NOT NULL AUTO_INCREMENT,
  `loai_phieu` varchar(20) NOT NULL,
  `thoi_gian` datetime NOT NULL,
  `nguoi_tao` bigint DEFAULT NULL,
  `ghi_chu` varchar(500) DEFAULT NULL,
  `tong_gia_tri` double NOT NULL DEFAULT '0',
  PRIMARY KEY (`ma_phieu_kho`),
  KEY `idx_phieu_kho_thoi_gian` (`thoi_gian`),
  CONSTRAINT `fk_phieu_kho_nguoi_tao` FOREIGN KEY (`nguoi_tao`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chi_tiet_phieu_kho` (
  `ma_chi_tiet` bigint NOT NULL AUTO_INCREMENT,
  `ma_phieu_kho` bigint NOT NULL,
  `ma_mat_hang` bigint NOT NULL,
  `so_luong_he_thong` int DEFAULT NULL,
  `so_luong_thuc_te` int DEFAULT NULL,
  `so_luong_thay_doi` int NOT NULL,
  `gia_tri` double NOT NULL DEFAULT '0',
  PRIMARY KEY (`ma_chi_tiet`),
  CONSTRAINT `fk_ctpk_phieu` FOREIGN KEY (`ma_phieu_kho`) REFERENCES `phieu_kho` (`ma_phieu_kho`),
  CONSTRAINT `fk_ctpk_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Nhân viên: thiết lập lương, ca làm việc, lịch làm việc, chấm công
CREATE TABLE IF NOT EXISTS `nhan_vien_luong` (
  `ma_tai_khoan` bigint NOT NULL,
  `loai_luong` varchar(20) NOT NULL,
  `muc_luong` double NOT NULL DEFAULT '0',
  `ty_le_hoa_hong` double NOT NULL DEFAULT '0',
  PRIMARY KEY (`ma_tai_khoan`),
  CONSTRAINT `fk_nvl_tai_khoan` FOREIGN KEY (`ma_tai_khoan`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `ca_lam_viec` (
  `ma_ca` bigint NOT NULL AUTO_INCREMENT,
  `ten_ca` varchar(50) NOT NULL,
  `gio_bat_dau` time NOT NULL,
  `gio_ket_thuc` time NOT NULL,
  PRIMARY KEY (`ma_ca`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `lich_lam_viec` (
  `ma_lich` bigint NOT NULL AUTO_INCREMENT,
  `ma_tai_khoan` bigint NOT NULL,
  `ngay` date NOT NULL,
  `ma_ca` bigint NOT NULL,
  PRIMARY KEY (`ma_lich`),
  UNIQUE KEY `uk_lich_lam_viec` (`ma_tai_khoan`,`ngay`,`ma_ca`),
  KEY `idx_lich_ngay` (`ngay`),
  CONSTRAINT `fk_llv_tai_khoan` FOREIGN KEY (`ma_tai_khoan`) REFERENCES `tai_khoan` (`id`),
  CONSTRAINT `fk_llv_ca` FOREIGN KEY (`ma_ca`) REFERENCES `ca_lam_viec` (`ma_ca`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `cham_cong` (
  `ma_cham_cong` bigint NOT NULL AUTO_INCREMENT,
  `ma_tai_khoan` bigint NOT NULL,
  `ngay` date NOT NULL,
  `gio_vao` datetime NOT NULL,
  `gio_ra` datetime DEFAULT NULL,
  `ghi_chu` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`ma_cham_cong`),
  KEY `idx_cham_cong_ngay` (`ngay`),
  KEY `idx_cham_cong_tk` (`ma_tai_khoan`,`ngay`),
  CONSTRAINT `fk_cc_tai_khoan` FOREIGN KEY (`ma_tai_khoan`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `tra_hang` (
  `ma_tra_hang` bigint NOT NULL AUTO_INCREMENT,
  `ma_hoa_don` bigint NOT NULL,
  `thoi_gian` datetime NOT NULL,
  `nguoi_tao` bigint NOT NULL,
  `ly_do` varchar(500) NOT NULL,
  `tong_tien_hoan` double NOT NULL,
  `phuong_thuc_hoan` varchar(20) NOT NULL,
  `diem_thu_hoi` int NOT NULL DEFAULT '0',
  `ma_hoa_don_doi` bigint DEFAULT NULL,
  `tru_no` double DEFAULT NULL,
  `nguoi_duyet` bigint DEFAULT NULL,
  PRIMARY KEY (`ma_tra_hang`),
  KEY `idx_tra_hang_thoi_gian` (`thoi_gian`),
  KEY `idx_tra_hang_hoa_don` (`ma_hoa_don`),
  CONSTRAINT `fk_tra_hang_hoa_don` FOREIGN KEY (`ma_hoa_don`) REFERENCES `hoa_don` (`ma_hoa_don`),
  CONSTRAINT `fk_tra_hang_nguoi_tao` FOREIGN KEY (`nguoi_tao`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chi_tiet_tra_hang` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ma_tra_hang` bigint NOT NULL,
  `ma_chi_tiet_hoa_don` bigint NOT NULL,
  `ma_mat_hang` bigint NOT NULL,
  `so_luong` int NOT NULL,
  `don_gia` double NOT NULL,
  `tien_hoan` double NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_cttra_tra_hang` (`ma_tra_hang`),
  KEY `idx_cttra_cthd` (`ma_chi_tiet_hoa_don`),
  CONSTRAINT `fk_cttra_tra_hang` FOREIGN KEY (`ma_tra_hang`) REFERENCES `tra_hang` (`ma_tra_hang`),
  CONSTRAINT `fk_cttra_cthd` FOREIGN KEY (`ma_chi_tiet_hoa_don`) REFERENCES `chi_tiet_hoa_don` (`id`),
  CONSTRAINT `fk_cttra_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `ca_thu_ngan` (
  `ma_ca_thu_ngan` bigint NOT NULL AUTO_INCREMENT,
  `ma_thu_ngan` bigint NOT NULL,
  `mo_luc` datetime NOT NULL,
  `dong_luc` datetime DEFAULT NULL,
  `tien_dau_ca` double NOT NULL,
  `so_hoa_don` int DEFAULT NULL,
  `doanh_thu` double DEFAULT NULL,
  `tien_mat_ban` double DEFAULT NULL,
  `tien_khong_dung_tien_mat` double DEFAULT NULL,
  `so_phieu_tra` int DEFAULT NULL,
  `tien_mat_hoan` double DEFAULT NULL,
  `tien_mat_du_kien` double DEFAULT NULL,
  `tien_mat_thuc_te` double DEFAULT NULL,
  `chenh_lech` double DEFAULT NULL,
  `ghi_chu` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`ma_ca_thu_ngan`),
  KEY `idx_ca_thu_ngan_tk` (`ma_thu_ngan`,`mo_luc`),
  CONSTRAINT `fk_ca_thu_ngan_tk` FOREIGN KEY (`ma_thu_ngan`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `thanh_toan_ncc` (
  `ma_thanh_toan` bigint NOT NULL AUTO_INCREMENT,
  `ma_nha_cung_cap` bigint NOT NULL,
  `ngay_thanh_toan` datetime NOT NULL,
  `so_tien` double NOT NULL,
  `phuong_thuc` varchar(20) NOT NULL,
  `ghi_chu` varchar(500) DEFAULT NULL,
  `nguoi_tao` bigint NOT NULL,
  PRIMARY KEY (`ma_thanh_toan`),
  KEY `idx_ttncc_ncc` (`ma_nha_cung_cap`),
  CONSTRAINT `fk_ttncc_ncc` FOREIGN KEY (`ma_nha_cung_cap`) REFERENCES `nha_cung_cap` (`ma_nha_cung_cap`),
  CONSTRAINT `fk_ttncc_nguoi_tao` FOREIGN KEY (`nguoi_tao`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `khuyen_mai` (
  `ma_khuyen_mai` bigint NOT NULL AUTO_INCREMENT,
  `ten` varchar(150) NOT NULL,
  `loai` varchar(20) NOT NULL,
  `ma_mat_hang` bigint DEFAULT NULL,
  `ma_mat_hang_2` bigint DEFAULT NULL,
  `so_luong_mua` int DEFAULT NULL,
  `so_luong_tang` int DEFAULT NULL,
  `gia_tri` double DEFAULT NULL,
  `don_toi_thieu` double DEFAULT NULL,
  `giam_toi_da` double DEFAULT NULL,
  `ma_code` varchar(30) DEFAULT NULL,
  `bat_dau` datetime DEFAULT NULL,
  `ket_thuc` datetime DEFAULT NULL,
  `dang_hoat_dong` tinyint(1) NOT NULL DEFAULT '1',
  `gioi_han_luot` int DEFAULT NULL,
  `so_lan_da_dung` int NOT NULL DEFAULT '0',
  `ngay_tao` datetime NOT NULL,
  PRIMARY KEY (`ma_khuyen_mai`),
  UNIQUE KEY `uk_khuyen_mai_ma_code` (`ma_code`),
  KEY `fk_khuyen_mai_mat_hang` (`ma_mat_hang`),
  KEY `fk_khuyen_mai_mat_hang_2` (`ma_mat_hang_2`),
  CONSTRAINT `fk_khuyen_mai_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`),
  CONSTRAINT `fk_khuyen_mai_mat_hang_2` FOREIGN KEY (`ma_mat_hang_2`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `nhat_ky` (
  `ma_nhat_ky` bigint NOT NULL AUTO_INCREMENT,
  `thoi_gian` datetime NOT NULL,
  `ma_tai_khoan` bigint DEFAULT NULL,
  `ten_dang_nhap` varchar(50) DEFAULT NULL,
  `hanh_dong` varchar(50) NOT NULL,
  `doi_tuong` varchar(100) DEFAULT NULL,
  `chi_tiet` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`ma_nhat_ky`),
  KEY `idx_nhat_ky_thoi_gian` (`thoi_gian`),
  KEY `idx_nhat_ky_tai_khoan` (`ma_tai_khoan`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Ảnh mặt hàng (để riêng bảng cho nhẹ danh sách mặt hàng)
CREATE TABLE IF NOT EXISTS `anh_mat_hang` (
  `ma_mat_hang` bigint NOT NULL,
  `du_lieu` mediumblob NOT NULL,
  `cap_nhat` datetime NOT NULL,
  PRIMARY KEY (`ma_mat_hang`),
  CONSTRAINT `fk_anh_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Giỏ hàng thu ngân tạm giữ
CREATE TABLE IF NOT EXISTS `hoa_don_tam` (
  `ma_hoa_don_tam` bigint NOT NULL AUTO_INCREMENT,
  `ten_dang_nhap` varchar(50) NOT NULL,
  `ghi_chu` varchar(100) DEFAULT NULL,
  `du_lieu` text NOT NULL,
  `so_mat_hang` int NOT NULL,
  `tam_tinh` double NOT NULL DEFAULT '0',
  `thoi_gian` datetime NOT NULL,
  PRIMARY KEY (`ma_hoa_don_tam`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Thông tin người mua khi khách cần hóa đơn VAT
CREATE TABLE IF NOT EXISTS `thong_tin_xuat_hoa_don` (
  `ma_hoa_don` bigint NOT NULL,
  `ten_don_vi` varchar(255) DEFAULT NULL,
  `ma_so_thue` varchar(20) DEFAULT NULL,
  `dia_chi` varchar(255) DEFAULT NULL,
  `email` varchar(150) DEFAULT NULL,
  `so_hoa_don_dien_tu` varchar(50) DEFAULT NULL,
  `cap_nhat` datetime NOT NULL,
  PRIMARY KEY (`ma_hoa_don`),
  CONSTRAINT `fk_ttxhd_hoa_don` FOREIGN KEY (`ma_hoa_don`) REFERENCES `hoa_don` (`ma_hoa_don`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Khách trả bớt tiền mua nợ (phiếu ghi nhầm thì hủy, không xóa)
CREATE TABLE IF NOT EXISTS `thu_no_khach` (
  `ma_thu_no` bigint NOT NULL AUTO_INCREMENT,
  `ma_khach_hang` bigint NOT NULL,
  `thoi_gian` datetime NOT NULL,
  `so_tien` double NOT NULL,
  `phuong_thuc` varchar(20) NOT NULL,
  `ghi_chu` varchar(500) DEFAULT NULL,
  `nguoi_thu` bigint NOT NULL,
  `huy_luc` datetime DEFAULT NULL,
  `nguoi_huy` bigint DEFAULT NULL,
  `ly_do_huy` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`ma_thu_no`),
  KEY `idx_thu_no_khach_hang` (`ma_khach_hang`),
  KEY `idx_thu_no_nguoi_thu` (`nguoi_thu`,`thoi_gian`),
  CONSTRAINT `fk_thu_no_khach_hang` FOREIGN KEY (`ma_khach_hang`) REFERENCES `khach_hang` (`ma_khach_hang`),
  CONSTRAINT `fk_thu_no_nguoi_thu` FOREIGN KEY (`nguoi_thu`) REFERENCES `tai_khoan` (`id`),
  CONSTRAINT `fk_thu_no_nguoi_huy` FOREIGN KEY (`nguoi_huy`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Sổ thu chi ngoài bán hàng (tiền điện, mặt bằng, rút tiền két...)
CREATE TABLE IF NOT EXISTS `thu_chi` (
  `ma_thu_chi` bigint NOT NULL AUTO_INCREMENT,
  `nhom` varchar(30) NOT NULL,
  `ngay` date NOT NULL,
  `so_tien` double NOT NULL,
  `phuong_thuc` varchar(20) NOT NULL,
  `tu_ket` tinyint(1) NOT NULL DEFAULT '0',
  `ghi_chu` varchar(500) DEFAULT NULL,
  `nguoi_tao` bigint NOT NULL,
  `tao_luc` datetime NOT NULL,
  `huy_luc` datetime DEFAULT NULL,
  `nguoi_huy` bigint DEFAULT NULL,
  `ly_do_huy` varchar(500) DEFAULT NULL,
  `thang_luong` char(7) DEFAULT NULL,
  PRIMARY KEY (`ma_thu_chi`),
  UNIQUE KEY `uk_thu_chi_thang_luong` (`thang_luong`),
  KEY `idx_thu_chi_ngay` (`ngay`),
  KEY `idx_thu_chi_nguoi_tao` (`nguoi_tao`,`tao_luc`),
  CONSTRAINT `fk_thu_chi_nguoi_tao` FOREIGN KEY (`nguoi_tao`) REFERENCES `tai_khoan` (`id`),
  CONSTRAINT `fk_thu_chi_nguoi_huy` FOREIGN KEY (`nguoi_huy`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Trả hàng cho nhà cung cấp: trừ kho đúng lô, trừ vào tiền còn nợ
CREATE TABLE IF NOT EXISTS `tra_hang_ncc` (
  `ma_phieu` bigint NOT NULL AUTO_INCREMENT,
  `ma_nha_cung_cap` bigint NOT NULL,
  `thoi_gian` datetime NOT NULL,
  `nguoi_tao` bigint NOT NULL,
  `ly_do` varchar(500) NOT NULL,
  `tong_tien` double NOT NULL,
  PRIMARY KEY (`ma_phieu`),
  KEY `idx_tra_hang_ncc_ncc` (`ma_nha_cung_cap`),
  CONSTRAINT `fk_tra_hang_ncc_ncc` FOREIGN KEY (`ma_nha_cung_cap`) REFERENCES `nha_cung_cap` (`ma_nha_cung_cap`),
  CONSTRAINT `fk_tra_hang_ncc_nguoi_tao` FOREIGN KEY (`nguoi_tao`) REFERENCES `tai_khoan` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chi_tiet_tra_hang_ncc` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ma_phieu` bigint NOT NULL,
  `ma_lo_hang` bigint NOT NULL,
  `ma_mat_hang` bigint NOT NULL,
  `so_luong` int NOT NULL,
  `gia_nhap` double NOT NULL,
  `thanh_tien` double NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `fk_cttn_phieu` FOREIGN KEY (`ma_phieu`) REFERENCES `tra_hang_ncc` (`ma_phieu`),
  CONSTRAINT `fk_cttn_lo_hang` FOREIGN KEY (`ma_lo_hang`) REFERENCES `lo_hang` (`ma_lo_hang`),
  CONSTRAINT `fk_cttn_mat_hang` FOREIGN KEY (`ma_mat_hang`) REFERENCES `mat_hang` (`ma_mat_hang`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Ảnh nhân viên (để riêng bảng cho nhẹ bảng tài khoản)
CREATE TABLE IF NOT EXISTS `anh_nhan_vien` (
  `ma_tai_khoan` bigint NOT NULL,
  `du_lieu` mediumblob NOT NULL,
  `cap_nhat` datetime NOT NULL,
  PRIMARY KEY (`ma_tai_khoan`),
  CONSTRAINT `fk_anh_nhan_vien` FOREIGN KEY (`ma_tai_khoan`) REFERENCES `tai_khoan` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Cài đặt cửa hàng: tên, địa chỉ in hóa đơn, tài khoản ngân hàng nhận tiền
CREATE TABLE IF NOT EXISTS `cai_dat` (
  `khoa` varchar(50) NOT NULL,
  `gia_tri` varchar(500) DEFAULT NULL,
  `cap_nhat` datetime NOT NULL,
  PRIMARY KEY (`khoa`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
