// Gửi giỏ hàng đang bán sang cửa sổ "Màn hình khách" (cùng máy, cùng trình duyệt) qua BroadcastChannel.
// Dùng chung cho trang Lập hóa đơn và trang Bán khi mất mạng.
window.ManHinhKhach = (() => {
    const channel = 'BroadcastChannel' in window ? new BroadcastChannel('man-hinh-khach') : null;
    let last = { type: 'idle' };
    let timer = null;
    // Màn hình khách vừa mở thì hỏi trạng thái hiện tại.
    channel?.addEventListener('message', (event) => {
        if (event.data && event.data.type === 'hello') channel.postMessage(last);
    });
    const send = (state) => {
        last = state;
        clearTimeout(timer);
        // Gõ số lượng liên tục thì chỉ gửi lần cuối.
        timer = setTimeout(() => channel?.postMessage(last), 120);
    };
    const sendNow = (state) => {
        last = state;
        clearTimeout(timer);
        channel?.postMessage(last);
    };
    /** Mở cửa sổ cho khách; có màn hình thứ hai thì đặt sang màn hình đó. */
    const open = async () => {
        let features = 'popup,width=1100,height=720';
        try {
            if ('getScreenDetails' in window) {
                const details = await window.getScreenDetails();
                const other = details.screens.find((screen) => screen !== details.currentScreen);
                if (other) {
                    features = `popup,left=${other.availLeft},top=${other.availTop},width=${other.availWidth},height=${other.availHeight}`;
                }
            }
        } catch (error) {
            // Không được phép đọc các màn hình: mở cửa sổ thường, người dùng tự kéo sang.
        }
        const opened = window.open('/man-hinh-khach', 'manhinhkhach', features);
        if (opened) {
            setTimeout(() => channel?.postMessage(last), 800);
        }
        return Boolean(opened);
    };
    return { send, sendNow, open };
})();
