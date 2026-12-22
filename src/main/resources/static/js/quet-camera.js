/*
 * Quét mã vạch bằng camera (điện thoại hoặc webcam).
 * Dùng bộ đọc có sẵn của trình duyệt nếu có (Chrome trên Android), không có thì dùng thư viện ZXing
 * (iPhone, máy tính). Camera chỉ mở được trên trang https hoặc trên chính máy chạy phần mềm.
 *
 *   QuetCamera.open({ title, continuous, onCode(code) })   // onCode trả về chữ để hiện, hoặc {text, error}
 *   QuetCamera.button(input, options)                        // thêm nút "Quét" ngay sau ô nhập
 *   QuetCamera.same(a, b)                                    // so mã: 0123 và 123 coi là một
 */
(() => {
    if (window.QuetCamera) return;
    const FORMATS = ['ean_13', 'ean_8', 'upc_a', 'upc_e', 'code_128', 'code_39', 'itf'];
    const ZXING_FORMATS = ['EAN_13', 'EAN_8', 'UPC_A', 'UPC_E', 'CODE_128', 'CODE_39', 'ITF'];
    let zxingLoading = null;

    const loadZxing = () => {
        if (window.ZXing) return Promise.resolve(window.ZXing);
        if (!zxingLoading) {
            zxingLoading = new Promise((resolve, reject) => {
                const script = document.createElement('script');
                script.src = '/js/zxing.min.js?v=0.21.3';
                script.onload = () => window.ZXing ? resolve(window.ZXing) : reject(new Error('zxing'));
                script.onerror = () => { zxingLoading = null; reject(new Error('zxing')); };
                document.head.appendChild(script);
            });
        }
        return zxingLoading;
    };

    const nativeDetector = async () => {
        if (!('BarcodeDetector' in window)) return null;
        try {
            const supported = await window.BarcodeDetector.getSupportedFormats();
            const formats = FORMATS.filter((format) => supported.includes(format));
            if (!formats.includes('ean_13')) return null;
            const detector = new window.BarcodeDetector({ formats });
            return async (video) => {
                const found = await detector.detect(video);
                return found.length ? found[0].rawValue : null;
            };
        } catch (error) {
            return null;
        }
    };

    const zxingDetector = async () => {
        const ZXing = await loadZxing();
        const hints = new Map();
        hints.set(ZXing.DecodeHintType.POSSIBLE_FORMATS, ZXING_FORMATS.map((name) => ZXing.BarcodeFormat[name]));
        hints.set(ZXing.DecodeHintType.TRY_HARDER, true);
        const reader = new ZXing.MultiFormatReader();
        reader.setHints(hints);
        const canvas = document.createElement('canvas');
        const context = canvas.getContext('2d', { willReadFrequently: true });
        let turn = 0;
        return async (video) => {
            const width = video.videoWidth, height = video.videoHeight;
            if (!width || !height) return null;
            // Lấy dải giữa khung hình (chỗ có khung ngắm), thu nhỏ cho nhanh.
            const cropW = Math.round(width * 0.9), cropH = Math.round(height * 0.5);
            const scale = Math.min(1, 900 / cropW);
            canvas.width = Math.round(cropW * scale);
            canvas.height = Math.round(cropH * scale);
            context.drawImage(video, (width - cropW) / 2, (height - cropH) / 2, cropW, cropH, 0, 0, canvas.width, canvas.height);
            turn++;
            try {
                const source = new ZXing.HTMLCanvasElementLuminanceSource(canvas);
                // Lượt chẵn dùng cách tách sáng tối khác, đọc được mã in mờ hoặc bị lóa.
                const binarizer = turn % 2 ? new ZXing.HybridBinarizer(source) : new ZXing.GlobalHistogramBinarizer(source);
                return reader.decode(new ZXing.BinaryBitmap(binarizer)).getText();
            } catch (error) {
                return null;
            } finally {
                reader.reset();
            }
        };
    };

    const beep = () => {
        try {
            const AudioContext = window.AudioContext || window.webkitAudioContext;
            const audio = beep.context || (beep.context = new AudioContext());
            const oscillator = audio.createOscillator();
            const gain = audio.createGain();
            oscillator.frequency.value = 1500;
            gain.gain.value = 0.15;
            oscillator.connect(gain).connect(audio.destination);
            oscillator.start();
            oscillator.stop(audio.currentTime + 0.09);
        } catch (error) { /* không có loa cũng không sao */ }
        if (navigator.vibrate) navigator.vibrate(60);
    };

    const style = () => {
        if (document.getElementById('quet-camera-style')) return;
        const css = document.createElement('style');
        css.id = 'quet-camera-style';
        css.textContent = `
.qc-overlay{position:fixed;inset:0;z-index:2147483000;background:#000;display:flex;flex-direction:column;color:#fff;
  font-family:"Segoe UI",Roboto,Arial,sans-serif}
.qc-head{display:flex;align-items:center;gap:10px;padding:12px 14px;background:rgba(0,0,0,.75)}
.qc-head strong{flex:1;font-size:17px}
.qc-head button{border:0;border-radius:10px;padding:10px 16px;font-size:16px;font-weight:600;cursor:pointer}
.qc-close{background:#fff;color:#111}
.qc-torch{background:#374151;color:#fff}
.qc-torch[aria-pressed="true"]{background:#facc15;color:#111}
.qc-view{position:relative;flex:1;overflow:hidden}
.qc-view video{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}
.qc-frame{position:absolute;left:5%;right:5%;top:25%;bottom:25%;border:3px solid rgba(255,255,255,.9);border-radius:14px;
  box-shadow:0 0 0 100vmax rgba(0,0,0,.35)}
.qc-frame::after{content:"";position:absolute;left:4%;right:4%;top:50%;height:2px;background:#f97316;box-shadow:0 0 8px #f97316}
.qc-frame.is-hit{border-color:#22c55e}
.qc-foot{padding:14px 16px 20px;background:rgba(0,0,0,.8);min-height:84px}
.qc-status{margin:0;color:#d1d5db;font-size:15px}
.qc-result{margin:6px 0 0;font-size:18px;font-weight:600}
.qc-result.is-error{color:#fca5a5}
.qc-result.is-ok{color:#86efac}
.qc-type{display:flex;gap:8px;margin-top:10px}
.qc-type input{flex:1;min-width:0;padding:10px;border-radius:8px;border:0;font-size:16px}
.qc-type button{border:0;border-radius:8px;padding:10px 14px;background:#ea580c;color:#fff;font-weight:600;font-size:15px}
.qc-button{display:inline-flex;align-items:center;gap:6px;white-space:nowrap}
.qc-button svg{width:18px;height:18px}
.scan-field{display:flex;gap:8px;align-items:stretch}
.scan-field>input,.scan-field>select{flex:1;min-width:0}
.scan-result{margin:8px 0 12px;padding:10px 14px;border-radius:10px;font-weight:600}
.scan-result.is-ok{background:#ecfdf5;color:#065f46}
.scan-result.is-error{background:#fef2f2;color:#991b1b}
.scan-add-one{grid-column:1/-1;font-weight:500;display:flex;align-items:center;gap:8px}
.scan-add-one input{width:18px;height:18px}
.qc-flash{animation:qc-flash 1.6s ease-out}
@keyframes qc-flash{0%{background:#fde68a}100%{background:transparent}}`;
        document.head.appendChild(css);
    };

    const el = (tag, className, text) => {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    };

    let current = null;

    const open = async (options = {}) => {
        if (current) return;
        if (!window.isSecureContext || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
            alert('Không mở được camera ở địa chỉ này. Hãy mở phần mềm bằng trang web có https '
                + '(trang trên Render) thì điện thoại mới cho dùng camera.');
            return;
        }
        style();
        const overlay = el('div', 'qc-overlay');
        overlay.setAttribute('role', 'dialog');
        overlay.setAttribute('aria-label', 'Quét mã vạch bằng camera');
        const head = el('div', 'qc-head');
        const title = el('strong', null, options.title || 'Quét mã vạch');
        const torch = el('button', 'qc-torch', 'Đèn');
        torch.type = 'button';
        torch.hidden = true;
        torch.setAttribute('aria-pressed', 'false');
        const close = el('button', 'qc-close', 'Xong');
        close.type = 'button';
        head.append(title, torch, close);
        const view = el('div', 'qc-view');
        const video = document.createElement('video');
        video.setAttribute('playsinline', '');
        video.muted = true;
        const frame = el('div', 'qc-frame');
        view.append(video, frame);
        const foot = el('div', 'qc-foot');
        const status = el('p', 'qc-status', 'Đang mở camera...');
        const result = el('p', 'qc-result');
        // Mã bị rách, mờ không quét được thì gõ tay.
        const typeRow = el('form', 'qc-type');
        const typeInput = el('input');
        typeInput.type = 'text';
        typeInput.inputMode = 'numeric';
        typeInput.placeholder = 'Không quét được? Gõ mã vào đây';
        typeInput.setAttribute('aria-label', 'Gõ mã vạch');
        const typeButton = el('button', null, 'Nhập');
        typeButton.type = 'submit';
        typeRow.append(typeInput, typeButton);
        foot.append(status, result, typeRow);
        overlay.append(head, view, foot);
        document.body.appendChild(overlay);
        const previousOverflow = document.body.style.overflow;
        document.body.style.overflow = 'hidden';

        // seen: lần cuối camera còn thấy từng mã. Mã còn nằm trong khung thì không tính lại;
        // phải đưa ra khỏi khung một lúc (đổi sang gói khác) mới tính tiếp.
        let stream = null, stopped = false, timer = 0, busy = false;
        const seen = new Map();
        const stop = () => {
            if (stopped) return;
            stopped = true;
            clearTimeout(timer);
            if (stream) stream.getTracks().forEach((track) => track.stop());
            overlay.remove();
            document.body.style.overflow = previousOverflow;
            document.removeEventListener('keydown', onKey);
            current = null;
            if (options.onClose) options.onClose();
        };
        const onKey = (event) => { if (event.key === 'Escape') stop(); };
        document.addEventListener('keydown', onKey);
        close.addEventListener('click', stop);
        current = { stop };

        const handle = (code, typed) => {
            code = String(code || '').trim();
            if (!code) return;
            const now = Date.now();
            const before = seen.get(code);
            seen.set(code, now);
            if (!typed && before && now - before < 1500) return;
            beep();
            frame.classList.add('is-hit');
            setTimeout(() => frame.classList.remove('is-hit'), 400);
            let answer;
            try {
                answer = options.onCode ? options.onCode(code) : null;
            } catch (error) {
                answer = { text: 'Có lỗi khi xử lý mã ' + code, error: true };
            }
            if (!options.continuous) { stop(); return; }
            const info = typeof answer === 'string' ? { text: answer } : (answer || { text: 'Đã quét: ' + code });
            result.textContent = info.text;
            result.className = 'qc-result ' + (info.error ? 'is-error' : 'is-ok');
            status.textContent = 'Đưa gói tiếp theo vào khung, hoặc bấm Xong.';
        };
        typeRow.addEventListener('submit', (event) => {
            event.preventDefault();
            const code = typeInput.value.trim();
            typeInput.value = '';
            if (code) handle(code, true);
        });

        try {
            stream = await navigator.mediaDevices.getUserMedia({
                audio: false,
                video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } }
            });
        } catch (error) {
            status.textContent = error && error.name === 'NotAllowedError'
                ? 'Chưa được phép dùng camera. Hãy bấm vào biểu tượng ổ khóa cạnh địa chỉ trang, cho phép Camera rồi thử lại.'
                : 'Không mở được camera trên máy này. Có thể gõ mã vào ô bên dưới.';
            return;
        }
        if (stopped) { stream.getTracks().forEach((track) => track.stop()); return; }
        video.srcObject = stream;
        try { await video.play(); } catch (error) { /* iPhone cần playsinline, đã đặt */ }
        const track = stream.getVideoTracks()[0];
        try {
            const capabilities = track.getCapabilities ? track.getCapabilities() : {};
            if (capabilities.torch) {
                torch.hidden = false;
                torch.addEventListener('click', async () => {
                    const on = torch.getAttribute('aria-pressed') !== 'true';
                    try {
                        await track.applyConstraints({ advanced: [{ torch: on }] });
                        torch.setAttribute('aria-pressed', String(on));
                    } catch (error) { torch.hidden = true; }
                });
            }
            if (capabilities.focusMode && capabilities.focusMode.includes('continuous')) {
                track.applyConstraints({ advanced: [{ focusMode: 'continuous' }] }).catch(() => {});
            }
        } catch (error) { /* máy không hỗ trợ đèn, bỏ qua */ }

        let detect = await nativeDetector();
        if (!detect) {
            try {
                detect = await zxingDetector();
            } catch (error) {
                status.textContent = 'Không tải được bộ đọc mã. Kiểm tra mạng rồi thử lại, hoặc gõ mã vào ô bên dưới.';
                return;
            }
        }
        if (stopped) return;
        status.textContent = options.continuous
            ? 'Đưa mã vạch vào giữa khung. Mỗi gói đưa vào một lần, đưa ra khỏi khung rồi mới đưa gói tiếp theo.'
            : 'Đưa mã vạch vào giữa khung, giữ yên một chút.';
        const loop = async () => {
            if (stopped) return;
            if (!busy && video.readyState >= 2) {
                busy = true;
                try {
                    const code = await detect(video);
                    if (code && !stopped) handle(code);
                } catch (error) { /* khung hình lỗi, bỏ qua */ }
                busy = false;
            }
            timer = setTimeout(loop, 120);
        };
        loop();
    };

    const ICON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">'
        + '<path d="M3 7V5a2 2 0 0 1 2-2h2M17 3h2a2 2 0 0 1 2 2v2M21 17v2a2 2 0 0 1-2 2h-2M7 21H5a2 2 0 0 1-2-2v-2"/>'
        + '<path d="M7 8v8M10 8v8M13 8v8M17 8v8"/></svg>';

    /** Thêm nút "Quét" ngay sau ô nhập. Không có onCode thì mã quét được điền vào ô và giả lập bấm Enter. */
    const button = (input, options = {}) => {
        if (!input || input.dataset.quetCamera) return null;
        input.dataset.quetCamera = '1';
        style();
        const node = document.createElement('button');
        node.type = 'button';
        node.className = (options.className || 'btn btn-secondary') + ' qc-button';
        node.innerHTML = ICON + '<span>' + (options.label || 'Quét') + '</span>';
        node.title = 'Quét mã vạch bằng camera';
        node.addEventListener('click', () => open({
            title: options.title,
            continuous: options.continuous,
            onClose: options.onClose,
            onCode: options.onCode || ((code) => {
                input.value = code;
                input.dispatchEvent(new Event('input', { bubbles: true }));
                input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
                if (options.submit && input.form) input.form.requestSubmit();
            })
        }));
        (options.after || input).insertAdjacentElement('afterend', node);
        return node;
    };

    const normalize = (code) => {
        const text = String(code || '').trim();
        return /^\d+$/.test(text) ? text.replace(/^0+(?=\d)/, '') : text.toUpperCase();
    };
    const same = (a, b) => !!a && !!b && normalize(a) === normalize(b);

    /** Tô sáng một dòng vừa quét để dễ nhìn. */
    const flash = (node) => {
        style();
        node.classList.remove('qc-flash');
        void node.offsetWidth;
        node.classList.add('qc-flash');
    };

    window.QuetCamera = { open, button, same, normalize, flash, stop: () => current && current.stop() };
})();
