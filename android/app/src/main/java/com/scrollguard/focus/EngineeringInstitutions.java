package com.scrollguard.focus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Engineering universities and affiliated colleges directory across Indian states/UTs. */
final class EngineeringInstitutions {
    static final String[] STATES = {
            "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh",
            "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand", "Karnataka",
            "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya",
            "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim",
            "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand",
            "West Bengal", "Andaman and Nicobar Islands", "Chandigarh", "Dadra and Nagar Haveli and Daman and Diu",
            "Delhi", "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry"
    };

    private static final String[] VTU_COLLEGES = {
            "Anjuman Institute of Technology and Management (AITM), Bhatkal (VTU)",
            "RV College of Engineering (RVCE), Bengaluru (VTU)",
            "BMS College of Engineering (BMSCE), Bengaluru (VTU)",
            "M.S. Ramaiah Institute of Technology (MSRIT), Bengaluru (VTU)",
            "Dayananda Sagar College of Engineering (DSCE), Bengaluru (VTU)",
            "Bangalore Institute of Technology (BIT), Bengaluru (VTU)",
            "BMS Institute of Technology and Management (BMSIT&M), Bengaluru (VTU)",
            "Nitte Meenakshi Institute of Technology (NMIT), Bengaluru (VTU)",
            "RNS Institute of Technology (RNSIT), Bengaluru (VTU)",
            "BNM Institute of Technology (BNMIT), Bengaluru (VTU)",
            "CMR Institute of Technology (CMRIT), Bengaluru (VTU)",
            "New Horizon College of Engineering (NHCE), Bengaluru (VTU)",
            "Sir M. Visvesvaraya Institute of Technology (Sir MVIT), Bengaluru (VTU)",
            "Dr. Ambedkar Institute of Technology (Dr. AIT), Bengaluru (VTU)",
            "JSS Academy of Technical Education (JSSATE), Bengaluru (VTU)",
            "MVJ College of Engineering, Bengaluru (VTU)",
            "Global Academy of Technology (GAT), Bengaluru (VTU)",
            "Cambridge Institute of Technology, Bengaluru (VTU)",
            "East Point College of Engineering & Technology, Bengaluru (VTU)",
            "Don Bosco Institute of Technology (DBIT), Bengaluru (VTU)",
            "Acharya Institute of Technology, Bengaluru (VTU)",
            "Sapthagiri College of Engineering, Bengaluru (VTU)",
            "The National Institute of Engineering (NIE), Mysuru (VTU)",
            "Sri Jayachamarajendra College of Engineering (SJCE / JSS STU), Mysuru (VTU)",
            "Vidyavardhaka College of Engineering (VVCE), Mysuru (VTU)",
            "Siddaganga Institute of Technology (SIT), Tumakuru (VTU)",
            "KLS Gogte Institute of Technology (GIT), Belagavi (VTU)",
            "SDM College of Engineering and Technology (SDMCET), Dharwad (VTU)",
            "Basaveshwar Engineering College (BEC), Bagalkot (VTU)",
            "Bapuji Institute of Engineering and Technology (BIET), Davanagere (VTU)",
            "UBDT College of Engineering, Davanagere (VTU)",
            "Malnad College of Engineering (MCE), Hassan (VTU)",
            "P.E.S. College of Engineering (PESCE), Mandya (VTU)",
            "PDA College of Engineering, Kalaburagi (VTU)",
            "NMAM Institute of Technology, Nitte (VTU)",
            "St Joseph Engineering College (SJEC), Mangaluru (VTU)",
            "Sahyadri College of Engineering & Management, Mangaluru (VTU)",
            "Canara Engineering College, Bantwal (VTU)",
            "Mangalore Institute of Technology & Engineering (MITE), Moodabidri (VTU)",
            "Alva's Institute of Engineering & Technology, Moodabidri (VTU)",
            "Shri Madhwa Vadiraja Institute of Technology (SMVITM), Udupi (VTU)",
            "Jawaharlal Nehru New College of Engineering (JNNCE), Shivamogga (VTU)",
            "Adichunchanagiri Institute of Technology (AIT), Chikkamagaluru (VTU)",
            "Tontadarya College of Engineering (TCE), Gadag (VTU)",
            "Rao Bahadur Y. Mahabaleswarappa Engineering College (RYMEC), Ballari (VTU)",
            "KLE Institute of Technology, Hubballi (VTU)"
    };

    private EngineeringInstitutions() { }

    static String[] forState(String state) {
        switch (state) {
            case "Karnataka": return new String[]{
                    "Visvesvaraya Technological University (VTU) - Belagavi",
                    "Indian Institute of Science (IISc), Bengaluru",
                    "NIT Karnataka (NITK), Surathkal",
                    "IIT Dharwad",
                    "PES University, Bengaluru"
            };
            case "Andhra Pradesh": return new String[]{"JNTU Kakinada", "JNTU Anantapur", "Andhra University", "IIT Tirupati", "NIT Andhra Pradesh"};
            case "Arunachal Pradesh": return new String[]{"NIT Arunachal Pradesh", "North Eastern Regional Institute of Science and Technology"};
            case "Assam": return new String[]{"Assam Science and Technology University", "IIT Guwahati", "NIT Silchar"};
            case "Bihar": return new String[]{"Aryabhatta Knowledge University", "IIT Patna", "NIT Patna"};
            case "Chhattisgarh": return new String[]{"Chhattisgarh Swami Vivekanand Technical University", "IIT Bhilai", "NIT Raipur"};
            case "Delhi": return new String[]{"Delhi Technological University", "IIT Delhi", "NIT Delhi", "Netaji Subhas University of Technology"};
            case "Goa": return new String[]{"Goa College of Engineering", "NIT Goa", "BITS Pilani, K K Birla Goa Campus"};
            case "Gujarat": return new String[]{"Gujarat Technological University", "IIT Gandhinagar", "NIT Surat"};
            case "Haryana": return new String[]{"Deenbandhu Chhotu Ram University of Science and Technology", "NIT Kurukshetra", "J.C. Bose University of Science and Technology"};
            case "Himachal Pradesh": return new String[]{"Himachal Pradesh Technical University", "IIT Mandi", "NIT Hamirpur"};
            case "Jharkhand": return new String[]{"IIT (ISM) Dhanbad", "NIT Jamshedpur", "BIT Mesra"};
            case "Kerala": return new String[]{"APJ Abdul Kalam Technological University", "IIT Palakkad", "NIT Calicut", "Cochin University of Science and Technology"};
            case "Madhya Pradesh": return new String[]{"Rajiv Gandhi Proudyogiki Vishwavidyalaya", "IIT Indore", "MANIT Bhopal"};
            case "Maharashtra": return new String[]{"Dr. Babasaheb Ambedkar Technological University", "IIT Bombay", "VNIT Nagpur", "College of Engineering Pune"};
            case "Manipur": return new String[]{"NIT Manipur", "Manipur Institute of Technology"};
            case "Meghalaya": return new String[]{"NIT Meghalaya", "North-Eastern Hill University"};
            case "Mizoram": return new String[]{"NIT Mizoram", "Mizoram University"};
            case "Nagaland": return new String[]{"NIT Nagaland", "Nagaland University"};
            case "Odisha": return new String[]{"Biju Patnaik University of Technology", "IIT Bhubaneswar", "NIT Rourkela"};
            case "Punjab": return new String[]{"IIT Ropar", "NIT Jalandhar", "Punjab Engineering College"};
            case "Rajasthan": return new String[]{"Rajasthan Technical University", "IIT Jodhpur", "MNIT Jaipur"};
            case "Sikkim": return new String[]{"NIT Sikkim", "Sikkim Manipal Institute of Technology"};
            case "Tamil Nadu": return new String[]{"Anna University", "IIT Madras", "NIT Tiruchirappalli"};
            case "Telangana": return new String[]{"JNTU Hyderabad", "IIT Hyderabad", "NIT Warangal", "Osmania University"};
            case "Tripura": return new String[]{"NIT Agartala", "Tripura University"};
            case "Uttar Pradesh": return new String[]{"Dr. A.P.J. Abdul Kalam Technical University", "IIT Kanpur", "IIT (BHU) Varanasi", "MNNIT Allahabad"};
            case "Uttarakhand": return new String[]{"Veer Madho Singh Bhandari Uttarakhand Technical University", "IIT Roorkee", "NIT Uttarakhand"};
            case "West Bengal": return new String[]{"Maulana Abul Kalam Azad University of Technology", "IIT Kharagpur", "NIT Durgapur", "Jadavpur University"};
            case "Chandigarh": return new String[]{"Punjab Engineering College"};
            case "Jammu and Kashmir": return new String[]{"IIT Jammu", "NIT Srinagar"};
            case "Puducherry": return new String[]{"NIT Puducherry", "Puducherry Technological University"};
            default: return new String[0];
        }
    }

    static String[] collegesUnder(String university) {
        if (university == null) return new String[0];
        if (university.contains("Visvesvaraya Technological University") || university.contains("(VTU)")) {
            return VTU_COLLEGES;
        }
        switch (university) {
            case "Anna University": return new String[]{
                    "College of Engineering, Guindy (CEG), Chennai",
                    "Madras Institute of Technology (MIT), Chromepet",
                    "SSN College of Engineering, Chennai",
                    "PSG College of Technology, Coimbatore",
                    "Thiagarajar College of Engineering (TCE), Madurai",
                    "Kumaraguru College of Technology (KCT), Coimbatore",
                    "Sri Sivasubramaniya Nadar / Sri Sairam Engineering College, Chennai",
                    "Rajalakshmi Engineering College, Chennai",
                    "Kongu Engineering College, Erode",
                    "Bannari Amman Institute of Technology, Sathyamangalam",
                    "Mepco Schlenk Engineering College, Sivakasi",
                    "Velammal Engineering College, Chennai"
            };
            case "JNTU Hyderabad": return new String[]{
                    "JNTUH College of Engineering, Hyderabad",
                    "VNR Vignana Jyothi Institute of Engineering & Technology (VNR VJIET)",
                    "Chaitanya Bharathi Institute of Technology (CBIT), Hyderabad",
                    "Vasavi College of Engineering, Hyderabad",
                    "Gokaraju Rangaraju Institute of Engineering & Technology (GRIET)",
                    "CVR College of Engineering, Hyderabad",
                    "Mahatma Gandhi Institute of Technology (MGIT), Hyderabad",
                    "BVRIT Hyderabad College of Engineering",
                    "Vardhaman College of Engineering, Hyderabad",
                    "MLR Institute of Technology, Hyderabad"
            };
            case "JNTU Kakinada": return new String[]{
                    "University College of Engineering Kakinada (JNTUK)",
                    "Gayatri Vidya Parishad College of Engineering, Visakhapatnam",
                    "Velagapudi Ramakrishna Siddhartha Engineering College, Vijayawada",
                    "RVR & JC College of Engineering, Guntur",
                    "Vasireddy Venkatadri Institute of Technology (VVIT), Guntur",
                    "SRKR Engineering College, Bhimavaram",
                    "Aditya Engineering College, Surampalem",
                    "Pragati Engineering College, Surampalem"
            };
            case "JNTU Anantapur": return new String[]{
                    "JNTUA College of Engineering, Anantapur",
                    "G Pulla Reddy Engineering College, Kurnool",
                    "Rajeev Gandhi Memorial College of Engineering (RGM), Nandyal",
                    "Madanapalle Institute of Technology & Science (MITS)",
                    "Annamacharya Institute of Technology & Sciences, Rajampet"
            };
            case "APJ Abdul Kalam Technological University": return new String[]{
                    "College of Engineering Trivandrum (CET)",
                    "TKM College of Engineering, Kollam",
                    "Government Engineering College (GEC), Thrissur",
                    "Govt. Model Engineering College (MEC), Kochi",
                    "Mar Athanasius College of Engineering (MACE), Kothamangalam",
                    "Rajagiri School of Engineering & Technology (RSET), Kochi",
                    "NSS College of Engineering, Palakkad",
                    "Muthoot Institute of Technology & Science (MITS), Ernakulam"
            };
            case "Dr. A.P.J. Abdul Kalam Technical University": return new String[]{
                    "Institute of Engineering and Technology (IET), Lucknow",
                    "Kamla Nehru Institute of Technology (KNIT), Sultanpur",
                    "Bundelkhand Institute of Engineering & Technology (BIET), Jhansi",
                    "JSS Academy of Technical Education, Noida",
                    "Ajay Kumar Garg Engineering College (AKGEC), Ghaziabad",
                    "KIET Group of Institutions, Ghaziabad",
                    "ABES Engineering College, Ghaziabad",
                    "Galgotias College of Engineering & Technology, Greater Noida",
                    "GL Bajaj Institute of Technology & Management, Greater Noida"
            };
            case "Gujarat Technological University": return new String[]{
                    "L.D. College of Engineering (LDCE), Ahmedabad",
                    "Vishwakarma Government Engineering College (VGEC), Chandkheda",
                    "Birla Vishvakarma Mahavidyalaya (BVM), Vallabh Vidyanagar",
                    "Dharmsinh Desai University (DDU), Nadiad",
                    "Sarvajanik College of Engineering & Technology (SCET), Surat",
                    "Sardar Vallabhbhai Patel Institute of Technology (SVIT), Vasad"
            };
            case "Dr. Babasaheb Ambedkar Technological University": return new String[]{
                    "DBATU University Campus, Lonere",
                    "Veermata Jijabai Technological Institute (VJTI), Mumbai",
                    "Sardar Patel Institute of Technology (SPIT), Mumbai",
                    "Pune Institute of Computer Technology (PICT), Pune",
                    "Vishwakarma Institute of Technology (VIT), Pune",
                    "Walchand College of Engineering, Sangli"
            };
            case "Rajiv Gandhi Proudyogiki Vishwavidyalaya": return new String[]{
                    "UIT RGPV, Bhopal",
                    "Shri Govindram Seksaria Institute of Technology & Science (SGSITS), Indore",
                    "Institute of Engineering & Technology (IET DAVV), Indore",
                    "Jabalpur Engineering College (JEC), Jabalpur",
                    "Madhav Institute of Technology & Science (MITS), Gwalior",
                    "Lakshmi Narain College of Technology (LNCT), Bhopal"
            };
            case "Maulana Abul Kalam Azad University of Technology": return new String[]{
                    "Institute of Engineering & Management (IEM), Kolkata",
                    "Heritage Institute of Technology, Kolkata",
                    "Techno Main Salt Lake, Kolkata",
                    "Haldia Institute of Technology, Haldia",
                    "Jalpaiguri Government Engineering College",
                    "Kalyani Government Engineering College"
            };
            case "Biju Patnaik University of Technology": return new String[]{
                    "Odisha University of Technology and Research (OUTR), Bhubaneswar",
                    "Veer Surendra Sai University of Technology (VSSUT), Burla",
                    "Indira Gandhi Institute of Technology (IGIT), Sarang",
                    "Silicon Institute of Technology, Bhubaneswar",
                    "C.V. Raman Global University, Bhubaneswar"
            };
            case "Rajasthan Technical University": return new String[]{
                    "University Department, RTU Kota",
                    "MBM University, Jodhpur",
                    "Swami Keshvanand Institute of Technology (SKIT), Jaipur",
                    "JECRC Foundation, Jaipur",
                    "Poornima College of Engineering, Jaipur"
            };
            case "Assam Science and Technology University": return new String[]{
                    "Assam Engineering College (AEC), Guwahati",
                    "Jorhat Engineering College (JEC)",
                    "Girijananda Chowdhury University, Guwahati"
            };
            case "Aryabhatta Knowledge University": return new String[]{
                    "MIT Muzaffarpur",
                    "Bhagalpur College of Engineering (BCE)",
                    "Gaya College of Engineering",
                    "Nalanda College of Engineering"
            };
            case "Chhattisgarh Swami Vivekanand Technical University": return new String[]{
                    "Bhilai Institute of Technology (BIT), Durg",
                    "Government Engineering College (GEC), Raipur",
                    "Rungta College of Engineering & Technology, Bhilai"
            };
            default: return new String[0];
        }
    }

    static String[] allSearchableForState(String state) {
        List<String> all = new ArrayList<>();
        String[] top = forState(state);
        Collections.addAll(all, top);
        for (String uni : top) {
            for (String col : collegesUnder(uni)) {
                if (!all.contains(col)) all.add(col);
            }
        }
        return all.toArray(new String[0]);
    }
}
