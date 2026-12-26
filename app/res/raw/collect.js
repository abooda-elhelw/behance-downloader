(function () {
    var urls = [];
    function add(value) {
        if (!value) return;
        var text = String(value).trim();
        if (text.indexOf('project_modules/') < 0) return;
        urls.push(text);
    }
    var images = document.querySelectorAll('img');
    for (var i = 0; i < images.length; i++) {
        var img = images[i];
        add(img.currentSrc);
        add(img.getAttribute('src'));
        add(img.getAttribute('data-src'));
        var set = img.getAttribute('srcset') || img.getAttribute('data-srcset');
        if (set) {
            var parts = set.split(',');
            for (var j = 0; j < parts.length; j++) {
                add(parts[j].trim().split(/\s+/)[0]);
            }
        }
    }
    try {
        var html = document.documentElement.innerHTML;
        var pattern = /https:\/\/mir-s3-cdn-cf\.behance\.net\/project_modules\/[a-z0-9_]+?\/[0-9a-f]+\d{6,}\.[0-9a-f]+\.(?:jpg|jpeg|png|gif|webp)/g;
        var match;
        while ((match = pattern.exec(html)) !== null) {
            urls.push(match[0]);
        }
    } catch (error) {
        // fall back to whatever the images above gave us
    }
    return urls.join('\n');
})()
