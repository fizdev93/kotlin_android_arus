package id.arus.app.feature.account.ui

import java.time.Year

/** A piece of a static legal page. */
sealed interface LegalBlock {
    data class Title(val text: String) : LegalBlock
    data class Heading(val text: String) : LegalBlock
    data class Paragraph(val text: String) : LegalBlock
    data class Bullets(val items: List<String>) : LegalBlock
    data class Note(val text: String) : LegalBlock
}

/** The texts of the web's pages/Terms.tsx and pages/PrivacyPolicy.tsx, word for word. */
object LegalTexts {

    val TERMS: List<LegalBlock> = listOf(
        LegalBlock.Title("Ketentuan Layanan Arus.id"),
        LegalBlock.Paragraph("Selamat datang di Arus.id. Ketentuan Layanan ini mengatur penggunaan website dan layanan kami. Dengan mengakses atau menggunakan layanan kami, Anda setuju untuk terikat pada ketentuan ini."),
        LegalBlock.Heading("1. Penerimaan Ketentuan"),
        LegalBlock.Paragraph("Dengan menggunakan Arus.id, Anda menerima dan setuju untuk mematuhi semua ketentuan dan kondisi yang tercantum dalam perjanjian ini. Jika Anda tidak setuju dengan salah satu bagian dari ketentuan ini, mohon hentikan penggunaan layanan kami."),
        LegalBlock.Heading("2. Deskripsi Layanan"),
        LegalBlock.Paragraph("Arus.id menyediakan platform untuk berbagai layanan digital. Kami berhak untuk mengubah, menambah, atau mengurangi fitur layanan kami kapan saja tanpa pemberitahuan sebelumnya."),
        LegalBlock.Heading("3. Akun Pengguna"),
        LegalBlock.Paragraph("Anda bertanggung jawab untuk menjaga keamanan akun Anda dan password Anda. Anda setuju untuk tidak mengungkapkan password Anda kepada siapa pun dan untuk memberitahu kami segera tentang penggunaan tidak sah dari akun Anda."),
        LegalBlock.Paragraph("Anda bertanggung jawab untuk semua aktivitas yang terjadi di bawah akun Anda. Anda setuju untuk memberikan informasi yang akurat dan lengkap saat mendaftar dan untuk memperbarui informasi tersebut sesuai kebutuhan."),
        LegalBlock.Heading("4. Penggunaan yang Diizinkan"),
        LegalBlock.Paragraph("Anda setuju untuk menggunakan Arus.id hanya untuk tujuan yang sah dan sesuai dengan semua hukum yang berlaku. Anda tidak boleh:"),
        LegalBlock.Bullets(
            listOf(
                "Melakukan aktivitas ilegal atau yang melanggar hukum",
                "Mengganggu atau mengganggu operasi normal dari layanan kami",
                "Mengupload atau mengirimkan konten yang berbahaya, memalukan, atau melanggar hak orang lain",
                "Mencoba mengakses akun pengguna lain tanpa izin",
                "Mengumpulkan atau melacak informasi pribadi orang lain",
            ),
        ),
        LegalBlock.Heading("5. Konten Pengguna"),
        LegalBlock.Paragraph("Setiap konten yang Anda upload atau kirim ke Arus.id tetap menjadi milik Anda. Namun, dengan mengunggah konten, Anda memberikan kepada kami lisensi untuk menggunakan, mereproduksi, memodifikasi, dan mendistribusikan konten tersebut."),
        LegalBlock.Heading("6. Pembatasan Tanggung Jawab"),
        LegalBlock.Paragraph("Dalam sejauh yang diizinkan oleh hukum yang berlaku, Arus.id tidak bertanggung jawab untuk kerusakan apa pun yang timbul dari penggunaan atau ketidakmampuan menggunakan layanan kami, termasuk kehilangan data, kehilangan keuntungan, atau kerusakan khusus, meskipun kami telah diberitahu tentang kemungkinan kerusakan tersebut."),
        LegalBlock.Heading("7. Jaminan Penafian"),
        LegalBlock.Paragraph("Layanan kami disediakan \"sebagaimana adanya\" tanpa jaminan apa pun, baik tersurat maupun tersirat. Kami tidak menjamin bahwa layanan kami akan bebas dari kesalahan atau gangguan, atau bahwa server kami bebas dari virus atau komponen berbahaya lainnya."),
        LegalBlock.Heading("8. Tautan ke Situs Lain"),
        LegalBlock.Paragraph("Arus.id mungkin berisi tautan ke situs web pihak ketiga. Kami tidak bertanggung jawab atas konten, kebijakan privasi, atau praktik dari situs eksternal tersebut. Kami menyarankan Anda untuk meninjau syarat dan ketentuan mereka sebelum menggunakan layanan mereka."),
        LegalBlock.Heading("9. Perubahan Ketentuan"),
        LegalBlock.Paragraph("Kami berhak untuk mengubah ketentuan ini kapan saja. Perubahan akan berlaku segera setelah diposting di website kami. Penggunaan layanan Anda yang berkelanjutan setelah perubahan tersebut berarti Anda menerima ketentuan yang direvisi."),
        LegalBlock.Heading("10. Penghentian Akun"),
        LegalBlock.Paragraph("Kami berhak untuk menghentikan atau menangguhkan akun Anda jika kami percaya bahwa Anda telah melanggar ketentuan ini atau hukum yang berlaku, tanpa pemberitahuan sebelumnya."),
        LegalBlock.Heading("11. Hubungi Kami"),
        LegalBlock.Paragraph("Jika Anda memiliki pertanyaan tentang Ketentuan Layanan ini, silakan hubungi kami melalui saluran komunikasi yang tersedia di website kami."),
        // web: {new Date().getFullYear()}.
        LegalBlock.Note("Terakhir diperbarui: ${Year.now().value}"),
    )

    val PRIVACY: List<LegalBlock> = listOf(
        LegalBlock.Title("Privacy Policy of Arus.id"),
        LegalBlock.Paragraph("Arus.id operates the www.arus.id website, which provides the SERVICE."),
        LegalBlock.Paragraph("This page is used to inform website visitors regarding our policies with the collection, use, and disclosure of Personal Information if anyone decided to use our Service, the arus website."),
        LegalBlock.Paragraph("If you choose to use our Service, then you agree to the collection and use of information in relation with this policy. The Personal Information that we collect are used for providing and improving the Service. We will not use or share your information with anyone except as described in this Privacy Policy. Our Privacy Policy was created with the help of the Privacy Policy Template Generator."),
        LegalBlock.Paragraph("The terms used in this Privacy Policy have the same meanings as in our Terms and Conditions, which is accessible at www.arus.id, unless otherwise defined in this Privacy Policy."),
        LegalBlock.Heading("Information Collection and Use"),
        LegalBlock.Paragraph("For a better experience while using our Service, we may require you to provide us with certain personally identifiable information, including but not limited to your name, phone number, and postal address. The information that we collect will be used to contact or identify you."),
        LegalBlock.Heading("Log Data"),
        LegalBlock.Paragraph("We want to inform you that whenever you visit our Service, we collect information that your browser sends to us that is called Log Data. This Log Data may include information such as your computer's Internet Protocol (\"IP\") address, browser version, pages of our Service that you visit, the time and date of your visit, the time spent on those pages, and other statistics."),
        LegalBlock.Heading("Cookies"),
        LegalBlock.Paragraph("Cookies are files with small amount of data that is commonly used an anonymous unique identifier. These are sent to your browser from the website that you visit and are stored on your computer's hard drive."),
        LegalBlock.Paragraph("Our website uses these \"cookies\" to collection information and to improve our Service. You have the option to either accept or refuse these cookies, and know when a cookie is being sent to your computer. If you choose to refuse our cookies, you may not be able to use some portions of our Service."),
        LegalBlock.Paragraph("For more general information on cookies, please read the Cookies article from the Privacy Policy Generator."),
        LegalBlock.Heading("Service Providers"),
        LegalBlock.Paragraph("We may employ third-party companies and individuals due to the following reasons:"),
        LegalBlock.Bullets(
            listOf(
                "To facilitate our Service;",
                "To provide the Service on our behalf;",
                "To perform Service-related services; or",
                "To assist us in analyzing how our Service is used.",
            ),
        ),
        LegalBlock.Paragraph("We want to inform our Service users that these third parties have access to your Personal Information. The reason is to perform the tasks assigned to them on our behalf. However, they are obligated not to disclose or use the information for any other purpose."),
        LegalBlock.Heading("Security"),
        LegalBlock.Paragraph("We value your trust in providing us your Personal Information, thus we are striving to use commercially acceptable means of protecting it. But remember that no method of transmission over the internet, or method of electronic storage is 100% secure and reliable, and we cannot guarantee its absolute security."),
        LegalBlock.Heading("Links to Other Sites"),
        LegalBlock.Paragraph("Our Service may contain links to other sites. If you click on a third-party link, you will be directed to that site. Note that these external sites are not operated by us. Therefore, we strongly advise you to review the Privacy Policy of these websites. We have no control over, and assume no responsibility for the content, privacy policies, or practices of any third-party sites or services."),
        LegalBlock.Heading("Children's Privacy"),
        LegalBlock.Paragraph("Our Services do not address anyone under the age of 13. We do not knowingly collect personal identifiable information from children under 13. In the case we discover that a child under 13 has provided us with personal information, we immediately delete this from our servers. If you are a parent or guardian and you are aware that your child has provided us with personal information, please contact us so that we will be able to do necessary actions."),
        LegalBlock.Heading("Changes to This Privacy Policy"),
        LegalBlock.Paragraph("We may update our Privacy Policy from time to time. Thus, we advise you to review this page periodically for any changes. We will notify you of any changes by posting the new Privacy Policy on this page. These changes are effective immediately, after they are posted on this page."),
        LegalBlock.Heading("Contact Us"),
        LegalBlock.Paragraph("If you have any questions or suggestions about our Privacy Policy, do not hesitate to contact us."),
    )
}
